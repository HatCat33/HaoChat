package com.haochat.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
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
class DirectMessagingFlowTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired
    private IdentityService identityService;

    @Autowired
    private DirectMessagingService messagingService;

    @Autowired
    private RealtimeTicketService ticketService;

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
    void duplicateClientMessageIdReturnsSameMessageAndUnreadStateIsConsistent() {
        Users users = users("message-idempotency");
        DirectMessagingService.Conversation conversation = messagingService.open(users.admin(), users.member().userId(),
                "open");
        UUID clientMessageId = UUID.randomUUID();

        DirectMessagingService.Message first = messagingService.send(users.admin(), conversation.id(), clientMessageId,
                "第一条消息", "send");
        DirectMessagingService.Message duplicate = messagingService.send(users.admin(), conversation.id(),
                clientMessageId, "不会覆盖原内容", "retry");

        assertThat(duplicate.id()).isEqualTo(first.id());
        assertThat(duplicate.content()).isEqualTo("第一条消息");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM realtime_outbox_events WHERE event_type = 'message.created'",
                Integer.class)).isEqualTo(2);
        assertThat(messagingService.messages(users.member(), conversation.id(), 0, 100)).containsExactly(first);
        assertThat(messagingService.conversations(users.admin()).getFirst().unreadCount()).isZero();
        assertThat(messagingService.conversations(users.member()).getFirst().unreadCount()).isEqualTo(1);

        DirectMessagingService.ReadReceipt receipt = messagingService.markRead(users.member(), conversation.id(), 1,
                "read");
        DirectMessagingService.ReadReceipt stale = messagingService.markRead(users.member(), conversation.id(), 0,
                "stale-read");
        assertThat(receipt.sequence()).isEqualTo(1);
        assertThat(stale.sequence()).isEqualTo(1);
        assertThat(messagingService.conversations(users.member()).getFirst().unreadCount()).isZero();
    }

    @Test
    void concurrentMessagesReceiveContinuousSequences() throws Exception {
        Users users = users("message-ordering");
        UUID conversationId = messagingService.open(users.admin(), users.member().userId(), "open").id();
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<DirectMessagingService.Message> firstTask = () -> {
                start.await();
                return messagingService.send(users.admin(), conversationId, UUID.randomUUID(), "并发甲", "send-a");
            };
            Callable<DirectMessagingService.Message> secondTask = () -> {
                start.await();
                return messagingService.send(users.member(), conversationId, UUID.randomUUID(), "并发乙", "send-b");
            };
            Future<DirectMessagingService.Message> first = executor.submit(firstTask);
            Future<DirectMessagingService.Message> second = executor.submit(secondTask);
            start.countDown();
            assertThat(List.of(first.get().sequence(), second.get().sequence())).containsExactlyInAnyOrder(1L, 2L);
        }
        assertThat(messagingService.messages(users.admin(), conversationId, 0, 100))
                .extracting(DirectMessagingService.Message::sequence).containsExactly(1L, 2L);
    }

    @Test
    void offlineSyncReturnsOnlyMessagesAfterCursorInOrder() {
        Users users = users("message-sync");
        UUID conversationId = messagingService.open(users.admin(), users.member().userId(), "open").id();
        messagingService.send(users.admin(), conversationId, UUID.randomUUID(), "消息一", "send-1");
        messagingService.send(users.admin(), conversationId, UUID.randomUUID(), "消息二", "send-2");
        messagingService.send(users.admin(), conversationId, UUID.randomUUID(), "消息三", "send-3");

        assertThat(messagingService.messages(users.member(), conversationId, 1, 100))
                .extracting(DirectMessagingService.Message::sequence).containsExactly(2L, 3L);
        assertThat(messagingService.messages(users.member(), conversationId, 3, 100)).isEmpty();
    }

    @Test
    void crossTenantAndNonMemberCannotOpenOrReadConversation() {
        Users first = users("message-tenant-a");
        Users second = users("message-tenant-b");
        UUID conversationId = messagingService.open(first.admin(), first.member().userId(), "open").id();

        ResponseStatusException crossTenantOpen = assertThrows(ResponseStatusException.class,
                () -> messagingService.open(first.admin(), second.member().userId(), "cross-open"));
        ResponseStatusException crossTenantRead = assertThrows(ResponseStatusException.class,
                () -> messagingService.messages(second.admin(), conversationId, 0, 100));

        assertThat(crossTenantOpen.getStatusCode().value()).isEqualTo(404);
        assertThat(crossTenantRead.getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void realtimeTicketIsShortLivedAndSingleUse() {
        Users users = users("message-ticket");
        RealtimeTicketService.Ticket ticket = ticketService.issue(users.member());

        assertThat(ticket.ticket()).doesNotContain("=").hasSizeGreaterThan(30);
        assertThat(ticketService.consume(ticket.ticket())).contains(users.member());
        assertThat(ticketService.consume(ticket.ticket())).isEmpty();
        assertThat(ticketService.consume("invalid-ticket")).isEmpty();
    }

    private Users users(String tenantCode) {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(tenantCode, tenantCode, "admin", "管理员",
                "strong-password-1", "bootstrap");
        AuthPrincipal admin = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin", "管理员",
                "TENANT_ADMIN");
        IdentityService.UserResult member = identityService.createUser(admin, "member", "成员", "strong-password-2",
                "create-user");
        AuthPrincipal memberPrincipal = new AuthPrincipal(bootstrap.tenantId(), member.id(), member.username(),
                member.displayName(), member.role());
        return new Users(admin, memberPrincipal);
    }

    private record Users(AuthPrincipal admin, AuthPrincipal member) { }
}
