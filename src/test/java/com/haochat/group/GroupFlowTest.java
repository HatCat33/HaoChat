package com.haochat.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.group.GroupService.GroupRole;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import com.haochat.notification.NotificationService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class GroupFlowTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired
    private IdentityService identityService;

    @Autowired
    private GroupService groupService;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("DELETE FROM in_app_notifications");
        jdbc.execute("DELETE FROM group_messages");
        jdbc.execute("DELETE FROM group_members");
        jdbc.execute("DELETE FROM group_chats");
        jdbc.execute("DELETE FROM realtime_connection_tickets");
        jdbc.execute("DELETE FROM direct_messages");
        jdbc.execute("DELETE FROM direct_conversation_members");
        jdbc.execute("DELETE FROM direct_conversations");
        jdbc.execute("DELETE FROM organization_role_assignments");
        jdbc.execute("DELETE FROM organization_role_permissions");
        jdbc.execute("DELETE FROM organization_roles");
        jdbc.execute("DELETE FROM department_memberships");
        jdbc.execute("DELETE FROM positions");
        jdbc.execute("DELETE FROM departments");
        jdbc.execute("DELETE FROM audit_events");
        jdbc.execute("DELETE FROM auth_sessions");
        jdbc.execute("DELETE FROM identity_verification_challenges");
        jdbc.execute("DELETE FROM invitations");
        jdbc.execute("DELETE FROM users");
        jdbc.execute("DELETE FROM login_attempts");
        jdbc.execute("DELETE FROM tenants");
    }

    @Test
    void lifecycleAndRolesEnforceOwnerManagerAndMemberBoundaries() {
        Users users = users("group-lifecycle");
        GroupService.GroupSummary group = groupService.create(users.owner(), "研发项目群",
                List.of(users.admin().userId(), users.member().userId()), "create");

        assertThat(group.role()).isEqualTo(GroupRole.OWNER);
        assertThat(group.memberCount()).isEqualTo(3);
        groupService.changeRole(users.owner(), group.id(), users.admin().userId(), GroupRole.ADMIN, "promote");
        groupService.invite(users.admin(), group.id(), List.of(users.invited().userId()), "invite");

        ResponseStatusException ordinaryInvite = assertThrows(ResponseStatusException.class,
                () -> groupService.invite(users.member(), group.id(), List.of(UUID.randomUUID()), "denied"));
        ResponseStatusException adminChangesAdmin = assertThrows(ResponseStatusException.class,
                () -> groupService.remove(users.admin(), group.id(), users.owner().userId(), "denied"));
        ResponseStatusException ownerLeaves = assertThrows(ResponseStatusException.class,
                () -> groupService.leave(users.owner(), group.id(), "leave"));
        assertThat(ordinaryInvite.getStatusCode().value()).isEqualTo(403);
        assertThat(adminChangesAdmin.getStatusCode().value()).isEqualTo(403);
        assertThat(ownerLeaves.getStatusCode().value()).isEqualTo(409);

        groupService.remove(users.admin(), group.id(), users.invited().userId(), "remove");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.messages(users.invited(), group.id(), 0, 100)).getStatusCode().value()).isEqualTo(404);

        groupService.transferOwner(users.owner(), group.id(), users.member().userId(), "transfer");
        groupService.leave(users.owner(), group.id(), "leave-after-transfer");
        assertThat(groupService.members(users.member(), group.id())).extracting(GroupService.Member::role)
                .containsExactlyInAnyOrder(GroupRole.OWNER, GroupRole.ADMIN);

        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.dissolve(users.member(), group.id(), "wrong", "dissolve")).getStatusCode().value())
                .isEqualTo(400);
        groupService.dissolve(users.member(), group.id(), "DISSOLVE", "dissolve");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.members(users.admin(), group.id())).getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void reliableGroupMessagesAreIdempotentOrderedAndReadCursorOnlyMovesForward() throws Exception {
        Users users = users("group-reliable");
        UUID groupId = groupService.create(users.owner(), "可靠消息群",
                List.of(users.member().userId()), "create").id();
        UUID clientMessageId = UUID.randomUUID();
        GroupService.GroupMessage first = groupService.send(users.owner(), groupId, clientMessageId, "第一条", "send");
        GroupService.GroupMessage duplicate = groupService.send(users.owner(), groupId, clientMessageId,
                "不能覆盖", "retry");
        assertThat(duplicate.id()).isEqualTo(first.id());
        assertThat(duplicate.content()).isEqualTo("第一条");

        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<GroupService.GroupMessage> ownerSend = () -> {
                start.await();
                return groupService.send(users.owner(), groupId, UUID.randomUUID(), "并发甲", "a");
            };
            Callable<GroupService.GroupMessage> secondOwnerSend = () -> {
                start.await();
                return groupService.send(users.owner(), groupId, UUID.randomUUID(), "并发乙", "b");
            };
            Future<GroupService.GroupMessage> left = executor.submit(ownerSend);
            Future<GroupService.GroupMessage> right = executor.submit(secondOwnerSend);
            start.countDown();
            assertThat(List.of(left.get().sequence(), right.get().sequence())).containsExactlyInAnyOrder(2L, 3L);
        }
        assertThat(groupService.messages(users.member(), groupId, 0, 100))
                .extracting(GroupService.GroupMessage::sequence).containsExactly(1L, 2L, 3L);
        assertThat(groupService.groups(users.member()).getFirst().unreadCount()).isEqualTo(3);
        assertThat(groupService.markRead(users.member(), groupId, 3, "read").sequence()).isEqualTo(3);
        assertThat(groupService.markRead(users.member(), groupId, 1, "stale").sequence()).isEqualTo(3);
        assertThat(groupService.groups(users.member()).getFirst().unreadCount()).isZero();
    }

    @Test
    void cursorPaginationCompletesMoreThanTwoHundredMessages() {
        Users users = users("group-pagination");
        UUID groupId = groupService.create(users.owner(), "离线补偿群", List.of(users.member().userId()), "create").id();
        for (int index = 1; index <= 205; index++) {
            groupService.send(users.owner(), groupId, UUID.randomUUID(), "消息-" + index, "send-" + index);
        }
        List<GroupService.GroupMessage> firstPage = groupService.messages(users.member(), groupId, 0, 200);
        List<GroupService.GroupMessage> secondPage = groupService.messages(users.member(), groupId,
                firstPage.getLast().sequence(), 200);
        assertThat(firstPage).hasSize(200);
        assertThat(secondPage).hasSize(5);
        assertThat(firstPage.getFirst().sequence()).isEqualTo(1);
        assertThat(secondPage.getLast().sequence()).isEqualTo(205);
    }

    @Test
    void crossTenantAndNonMemberCannotSeeGroup() {
        Users first = users("group-tenant-a");
        Users second = users("group-tenant-b");
        UUID groupId = groupService.create(first.owner(), "隔离群", List.of(first.member().userId()), "create").id();

        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.members(second.owner(), groupId)).getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.send(first.invited(), groupId, UUID.randomUUID(), "越权", "send"))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(groupService.groups(second.owner())).isEmpty();
    }

    @Test
    void governanceAnnouncementMentionsAndPreferencesEnforceServerPolicies() {
        Users users = users("group-governance");
        UUID groupId = groupService.create(users.owner(), "治理群",
                List.of(users.admin().userId(), users.member().userId()), "create").id();
        groupService.changeRole(users.owner(), groupId, users.admin().userId(), GroupRole.ADMIN, "promote");

        GroupService.GroupSummary changed = groupService.updateProfile(users.admin(), groupId, "治理项目群",
                "仅本群成员可见的简介", "profile");
        assertThat(changed.name()).isEqualTo("治理项目群");
        assertThat(changed.description()).isEqualTo("仅本群成员可见的简介");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.updateProfile(users.member(), groupId, "越权", "", "denied"))
                .getStatusCode().value()).isEqualTo(403);

        GroupService.Announcement announcement = groupService.publishAnnouncement(users.admin(), groupId,
                "请确认本周发布窗口", "announcement");
        assertThat(groupService.confirmAnnouncement(users.member(), groupId, announcement.id(), "confirm")
                .confirmedCount()).isEqualTo(1);
        assertThat(groupService.confirmAnnouncement(users.member(), groupId, announcement.id(), "retry")
                .confirmedCount()).isEqualTo(1);

        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.send(users.member(), groupId, UUID.randomUUID(), "@所有人 越权", true,
                        List.of(), "denied-all")).getStatusCode().value()).isEqualTo(403);
        GroupService.GroupMessage mention = groupService.send(users.admin(), groupId, UUID.randomUUID(),
                "请成员确认", false, List.of(users.member().userId()), "mention");
        assertThat(mention.mentionedUserIds()).containsExactly(users.member().userId());
        assertThat(notificationService.notifications(users.member(), true, 100))
                .extracting(NotificationService.Notification::type)
                .contains("GROUP_ANNOUNCEMENT", "GROUP_MENTION");

        groupService.updatePolicy(users.owner(), groupId, true,
                GroupService.MemberListVisibility.MANAGERS_ONLY, "CONFIRM_GOVERNANCE_CHANGE", "policy");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.members(users.member(), groupId)).getStatusCode().value()).isEqualTo(403);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.send(users.member(), groupId, UUID.randomUUID(), "禁言期间发送", "muted"))
                .getStatusCode().value()).isEqualTo(403);
        groupService.send(users.admin(), groupId, UUID.randomUUID(), "管理员仍可发送", "manager-send");

        groupService.updatePolicy(users.owner(), groupId, false,
                GroupService.MemberListVisibility.ALL_MEMBERS, "CONFIRM_GOVERNANCE_CHANGE", "unmute-all");
        groupService.updateMemberMute(users.admin(), groupId, users.member().userId(), Instant.now().plusSeconds(600),
                "CONFIRM_MEMBER_MUTE", "member-mute");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.send(users.member(), groupId, UUID.randomUUID(), "单人禁言", "muted-member"))
                .getStatusCode().value()).isEqualTo(403);

        groupService.updatePreference(users.member(), groupId, true, true, "待发送草稿", "preference");
        GroupService.GroupSummary memberView = groupService.groups(users.member()).getFirst();
        GroupService.GroupSummary ownerView = groupService.groups(users.owner()).getFirst();
        assertThat(memberView.pinned()).isTrue();
        assertThat(memberView.muted()).isTrue();
        assertThat(memberView.draft()).isEqualTo("待发送草稿");
        assertThat(ownerView.pinned()).isFalse();
        assertThat(ownerView.draft()).isEmpty();
    }

    @Test
    void crossTenantCannotChangeGovernanceOrMentionForeignUser() {
        Users first = users("group-governance-a");
        Users second = users("group-governance-b");
        UUID groupId = groupService.create(first.owner(), "隔离治理群", List.of(first.member().userId()), "create").id();

        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.updatePolicy(second.owner(), groupId, true,
                        GroupService.MemberListVisibility.MANAGERS_ONLY, "CONFIRM_GOVERNANCE_CHANGE", "cross"))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> groupService.send(first.owner(), groupId, UUID.randomUUID(), "跨租户提醒", false,
                        List.of(second.member().userId()), "cross-mention")).getStatusCode().value()).isEqualTo(400);
    }

    private Users users(String tenantCode) {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(tenantCode, tenantCode, "owner", "群主",
                "strong-password-1", "bootstrap");
        AuthPrincipal owner = principal(bootstrap.tenantId(), bootstrap.userId(), "owner", "群主", "TENANT_ADMIN");
        AuthPrincipal admin = create(owner, "admin", "管理员", "strong-password-2");
        AuthPrincipal member = create(owner, "member", "成员", "strong-password-3");
        AuthPrincipal invited = create(owner, "invited", "待邀请成员", "strong-password-4");
        return new Users(owner, admin, member, invited);
    }

    private AuthPrincipal create(AuthPrincipal actor, String username, String displayName, String password) {
        IdentityService.UserResult user = identityService.createUser(actor, username, displayName, password, "create");
        return principal(actor.tenantId(), user.id(), user.username(), user.displayName(), user.role());
    }

    private AuthPrincipal principal(UUID tenantId, UUID userId, String username, String displayName, String role) {
        return new AuthPrincipal(tenantId, userId, username, displayName, role);
    }

    private record Users(AuthPrincipal owner, AuthPrincipal admin, AuthPrincipal member, AuthPrincipal invited) { }
}
