package com.haochat.group.infrastructure;



import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import com.haochat.group.GroupService;
import com.haochat.group.GroupService.*;
import com.haochat.collaboration.MessagePolicyReader;
import com.haochat.file.api.SecureFileAccess;
import com.haochat.group.api.GroupMessageCollaboration;
import com.haochat.group.api.GroupMessageCollaboration.MessageSnapshot;
import com.haochat.identity.AuthPrincipal;
import com.haochat.messaging.api.RealtimePublisher;
import com.haochat.notification.api.NotificationPublisher;
import com.haochat.shared.audit.AuditLogPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class JdbcGroupService extends GroupService implements GroupMessageCollaboration  {

    private final JdbcTemplate jdbc;
    private final GroupWorkspaceReader workspaceReader;
    private final RealtimePublisher realtimePublisher;
    private final NotificationPublisher notificationPublisher;
    private final SecureFileAccess fileAccess;
    private final AuditLogPort auditLog;
    private final MessagePolicyReader messagePolicies;
    private final ObjectMapper objectMapper;

    public JdbcGroupService(JdbcTemplate jdbc, RealtimePublisher realtimePublisher,
            NotificationPublisher notificationPublisher, SecureFileAccess fileAccess, AuditLogPort auditLog,
            MessagePolicyReader messagePolicies, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.workspaceReader = new GroupWorkspaceReader(jdbc);
        this.realtimePublisher = realtimePublisher;
        this.notificationPublisher = notificationPublisher;
        this.fileAccess = fileAccess;
        this.auditLog = auditLog;
        this.messagePolicies = messagePolicies;
        this.objectMapper = objectMapper;
    }

    @Autowired
    public JdbcGroupService(GroupPersistence persistence, RealtimePublisher realtimePublisher,
            NotificationPublisher notificationPublisher, SecureFileAccess fileAccess, AuditLogPort auditLog,
            MessagePolicyReader messagePolicies, ObjectMapper objectMapper) {
        this(persistence.jdbc(), realtimePublisher, notificationPublisher, fileAccess, auditLog, messagePolicies,
                objectMapper);
    }

    @Transactional
    public GroupSummary create(AuthPrincipal actor, String name, List<UUID> requestedMemberIds, GroupType groupType,
            String templateKey, String requestId) {
        LinkedHashSet<UUID> memberIds = new LinkedHashSet<>(requestedMemberIds);
        memberIds.add(actor.userId());
        requireActiveUsers(actor.tenantId(), memberIds);
        GroupTemplate template = templateKey == null || templateKey.isBlank() ? null
                : requireTemplate(actor.tenantId(), templateKey);
        GroupType effectiveType = template == null ? groupType : template.groupType();
        String description = template == null ? "" : template.description();
        boolean muteAll = template != null && template.muteAll();
        MemberListVisibility visibility = template == null ? MemberListVisibility.ALL_MEMBERS
                : template.memberListVisibility();
        UUID groupId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO group_chats
                    (id, tenant_id, name, description, mute_all, member_list_visibility, created_by, group_type, template_key)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, groupId, actor.tenantId(), name.trim(), description, muteAll, visibility.name(), actor.userId(),
                effectiveType.name(), template == null ? null : template.templateKey());
        for (UUID userId : memberIds) {
            jdbc.update("""
                    INSERT INTO group_members (tenant_id, group_id, user_id, role)
                    VALUES (?, ?, ?, ?)
                    """, actor.tenantId(), groupId, userId,
                    userId.equals(actor.userId()) ? GroupRole.OWNER.name() : GroupRole.MEMBER.name());
        }
        audit(actor, "GROUP_CREATED", groupId, requestId);
        List<UUID> invitedUserIds = memberIds.stream().filter(userId -> !userId.equals(actor.userId())).toList();
        invitedUserIds.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId,
                "group.membership.added", Map.of("groupId", groupId),
                eventKey("group.membership.added", groupId, requestId, userId)));
        invitedUserIds.forEach(userId -> notificationPublisher.publish(actor.tenantId(), userId,
                "GROUP_INVITED", actor.userId(), "GROUP", groupId));
        return summary(actor, groupId);
    }

    public List<GroupTemplate> templates(AuthPrincipal actor) {
        return jdbc.query("""
                SELECT template_key, name, group_type, description, mute_all, member_list_visibility, active
                FROM group_templates WHERE tenant_id = ? AND active = TRUE ORDER BY name, template_key
                """, (rs, row) -> template(rs), actor.tenantId());
    }

    @Transactional
    public GroupTemplate upsertTemplate(AuthPrincipal actor, String templateKey, String name, GroupType groupType,
            String description, boolean muteAll, MemberListVisibility memberListVisibility, boolean active,
            String requestId) {
        if (!actor.isTenantAdmin()) throw forbidden("需要企业管理员权限");
        String key = templateKey.trim();
        if (!key.matches("[A-Za-z0-9._-]{1,80}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "群模板键格式不正确");
        }
        jdbc.update("""
                INSERT INTO group_templates
                    (id, tenant_id, template_key, name, group_type, description, mute_all,
                     member_list_visibility, active, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, template_key) DO UPDATE SET
                    name = EXCLUDED.name, group_type = EXCLUDED.group_type, description = EXCLUDED.description,
                    mute_all = EXCLUDED.mute_all, member_list_visibility = EXCLUDED.member_list_visibility,
                    active = EXCLUDED.active, updated_at = CURRENT_TIMESTAMP
                """, UUID.randomUUID(), actor.tenantId(), key, name.trim(), groupType.name(), description.trim(),
                muteAll, memberListVisibility.name(), active, actor.userId());
        audit(actor, "GROUP_TEMPLATE_CHANGED", actor.tenantId(), requestId);
        return findTemplate(actor.tenantId(), key);
    }

    public List<GroupSummary> groups(AuthPrincipal actor) {
        return jdbc.query("""
                SELECT g.id, g.name, g.description, g.mute_all, g.member_list_visibility,
                       g.group_type, g.template_key,
                       g.last_sequence, gm.last_read_sequence, gm.role,
                       latest.content latest_content, latest.created_at latest_created_at,
                       COALESCE(pref.pinned, FALSE) pinned, COALESCE(pref.muted, FALSE) muted,
                       COALESCE(pref.draft, '') draft,
                       (SELECT COUNT(*) FROM group_members members WHERE members.group_id = g.id) member_count
                FROM group_members gm
                JOIN group_chats g ON g.id = gm.group_id AND g.tenant_id = gm.tenant_id
                LEFT JOIN LATERAL (
                    SELECT COALESCE(content, '[文件]') content, created_at FROM group_messages
                    WHERE group_id = g.id ORDER BY sequence DESC LIMIT 1
                ) latest ON TRUE
                LEFT JOIN conversation_preferences pref ON pref.tenant_id = gm.tenant_id
                    AND pref.user_id = gm.user_id AND pref.conversation_type = 'GROUP'
                    AND pref.conversation_id = g.id
                WHERE gm.tenant_id = ? AND gm.user_id = ? AND g.status = 'ACTIVE'
                ORDER BY COALESCE(pref.pinned, FALSE) DESC,
                         COALESCE(latest.created_at, g.created_at) DESC, g.id
                """, (rs, row) -> summary(rs), actor.tenantId(), actor.userId());
    }

    public List<Member> members(AuthPrincipal actor, UUID groupId) {
        GroupRole role = requireMember(actor, groupId);
        String visibility = jdbc.queryForObject("""
                SELECT member_list_visibility FROM group_chats WHERE tenant_id = ? AND id = ?
                """, String.class, actor.tenantId(), groupId);
        if (role == GroupRole.MEMBER && "MANAGERS_ONLY".equals(visibility)) {
            throw forbidden("成员列表仅群主和管理员可见");
        }
        return jdbc.query("""
                SELECT gm.user_id, u.username, u.display_name, gm.role, gm.muted_until, gm.joined_at
                FROM group_members gm
                JOIN identity_user_projection u ON u.id = gm.user_id AND u.tenant_id = gm.tenant_id
                WHERE gm.tenant_id = ? AND gm.group_id = ?
                ORDER BY CASE gm.role WHEN 'OWNER' THEN 0 WHEN 'ADMIN' THEN 1 ELSE 2 END,
                         gm.joined_at, gm.user_id
                """, (rs, row) -> new Member(rs.getObject("user_id", UUID.class), rs.getString("username"),
                        rs.getString("display_name"), GroupRole.valueOf(rs.getString("role")),
                        rs.getTimestamp("muted_until") == null ? null : rs.getTimestamp("muted_until").toInstant(),
                        rs.getTimestamp("joined_at").toInstant()), actor.tenantId(), groupId);
    }

    @Transactional
    public List<Member> invite(AuthPrincipal actor, UUID groupId, List<UUID> requestedUserIds, String requestId) {
        requireManager(actor, groupId);
        LinkedHashSet<UUID> userIds = new LinkedHashSet<>(requestedUserIds);
        userIds.remove(actor.userId());
        if (userIds.isEmpty()) {
            return members(actor, groupId);
        }
        requireActiveUsers(actor.tenantId(), userIds);
        LinkedHashSet<UUID> invitedUserIds = new LinkedHashSet<>();
        for (UUID userId : userIds) {
            int inserted = jdbc.update("""
                    INSERT INTO group_members (tenant_id, group_id, user_id, role)
                    VALUES (?, ?, ?, 'MEMBER') ON CONFLICT (group_id, user_id) DO NOTHING
                    """, actor.tenantId(), groupId, userId);
            if (inserted > 0) {
                invitedUserIds.add(userId);
            }
        }
        audit(actor, "GROUP_MEMBERS_INVITED", groupId, requestId);
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        invitedUserIds.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId,
                "group.membership.added", Map.of("groupId", groupId),
                eventKey("group.membership.added", groupId, requestId, userId)));
        publishMembershipChanged(actor.tenantId(), memberIds, groupId, requestId);
        invitedUserIds.forEach(userId -> notificationPublisher.publish(actor.tenantId(), userId,
                "GROUP_INVITED", actor.userId(), "GROUP", groupId));
        return members(actor, groupId);
    }

    @Transactional
    public void remove(AuthPrincipal actor, UUID groupId, UUID userId, String requestId) {
        GroupRole actorRole = requireManager(actor, groupId);
        GroupRole targetRole = memberRole(actor.tenantId(), groupId, userId);
        if (targetRole == null) {
            throw notFound();
        }
        if (targetRole == GroupRole.OWNER || actor.userId().equals(userId)
                || actorRole == GroupRole.ADMIN && targetRole != GroupRole.MEMBER) {
            throw forbidden("无权移除该群成员");
        }
        jdbc.update("DELETE FROM group_members WHERE tenant_id = ? AND group_id = ? AND user_id = ?",
                actor.tenantId(), groupId, userId);
        fileAccess.revokeFromConversation(actor, "GROUP", groupId, List.of(userId), requestId);
        audit(actor, "GROUP_MEMBER_REMOVED", groupId, requestId);
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        realtimePublisher.publish(actor.tenantId(), userId, "group.membership.removed", Map.of("groupId", groupId),
                eventKey("group.membership.removed", groupId, requestId, userId));
        publishMembershipChanged(actor.tenantId(), memberIds, groupId, requestId);
    }

    @Transactional
    public Member changeRole(AuthPrincipal actor, UUID groupId, UUID userId, GroupRole newRole, String requestId) {
        requireOwner(actor, groupId);
        if (newRole == GroupRole.OWNER || actor.userId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "群主角色必须通过转让操作变更");
        }
        GroupRole currentRole = memberRole(actor.tenantId(), groupId, userId);
        if (currentRole == null) {
            throw notFound();
        }
        jdbc.update("UPDATE group_members SET role = ? WHERE tenant_id = ? AND group_id = ? AND user_id = ?",
                newRole.name(), actor.tenantId(), groupId, userId);
        audit(actor, "GROUP_MEMBER_ROLE_CHANGED", groupId, requestId);
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        publishMembershipChanged(actor.tenantId(), memberIds, groupId, requestId);
        return members(actor, groupId).stream().filter(member -> member.userId().equals(userId)).findFirst()
                .orElseThrow(this::notFound);
    }

    @Transactional
    public void transferOwner(AuthPrincipal actor, UUID groupId, UUID newOwnerUserId, String requestId) {
        requireOwner(actor, groupId);
        GroupRole targetRole = memberRole(actor.tenantId(), groupId, newOwnerUserId);
        if (targetRole == null || actor.userId().equals(newOwnerUserId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "新群主必须是其他在群成员");
        }
        jdbc.update("UPDATE group_members SET role = 'ADMIN' WHERE tenant_id = ? AND group_id = ? AND user_id = ?",
                actor.tenantId(), groupId, actor.userId());
        jdbc.update("UPDATE group_members SET role = 'OWNER' WHERE tenant_id = ? AND group_id = ? AND user_id = ?",
                actor.tenantId(), groupId, newOwnerUserId);
        audit(actor, "GROUP_OWNER_TRANSFERRED", groupId, requestId);
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        publishMembershipChanged(actor.tenantId(), memberIds, groupId, requestId);
    }

    @Transactional
    public void leave(AuthPrincipal actor, UUID groupId, String requestId) {
        GroupRole role = requireMember(actor, groupId);
        if (role == GroupRole.OWNER) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "群主转让群主身份后才能退出");
        }
        jdbc.update("DELETE FROM group_members WHERE tenant_id = ? AND group_id = ? AND user_id = ?",
                actor.tenantId(), groupId, actor.userId());
        fileAccess.revokeFromConversation(actor, "GROUP", groupId, List.of(actor.userId()), requestId);
        audit(actor, "GROUP_MEMBER_LEFT", groupId, requestId);
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        realtimePublisher.publish(actor.tenantId(), actor.userId(), "group.membership.removed",
                Map.of("groupId", groupId),
                eventKey("group.membership.removed", groupId, requestId, actor.userId()));
        publishMembershipChanged(actor.tenantId(), memberIds, groupId, requestId);
    }

    @Transactional
    public void dissolve(AuthPrincipal actor, UUID groupId, String confirmation, String requestId) {
        requireOwner(actor, groupId);
        if (!"DISSOLVE".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "解散群需要显式确认");
        }
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        jdbc.update("""
                UPDATE group_chats SET status = 'DISSOLVED', dissolved_at = CURRENT_TIMESTAMP,
                       updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND id = ?
                """, actor.tenantId(), groupId);
        fileAccess.revokeFromConversation(actor, "GROUP", groupId, memberIds, requestId);
        audit(actor, "GROUP_DISSOLVED", groupId, requestId);
        memberIds.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId, "group.dissolved",
                Map.of("groupId", groupId), eventKey("group.dissolved", groupId, requestId, userId)));
    }

    public List<GroupMessage> messages(AuthPrincipal actor, UUID groupId, long afterSequence, int limit) {
        requireMember(actor, groupId);
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return jdbc.query("""
                SELECT m.tenant_id, m.id, m.group_id, m.sender_user_id, u.display_name sender_display_name,
                       m.client_message_id, m.sequence, m.message_type, m.content, m.file_id,
                       m.voice_duration_seconds, m.mention_all, m.reply_to_message_id, m.important,
                       m.edited_at, m.recalled_at, m.created_at
                FROM group_messages m
                JOIN identity_user_projection u ON u.id = m.sender_user_id AND u.tenant_id = m.tenant_id
                WHERE m.tenant_id = ? AND m.group_id = ? AND m.sequence > ?
                ORDER BY m.sequence LIMIT ?
                """, (rs, row) -> message(rs, actor.userId()), actor.tenantId(), groupId,
                Math.max(0, afterSequence), safeLimit);
    }

    @Transactional
    public GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
            String requestId) {
        return send(actor, groupId, clientMessageId, content, false, List.of(), null, false, null, requestId);
    }

    @Transactional
    public GroupMessage sendFile(AuthPrincipal actor, UUID groupId, UUID clientMessageId, UUID fileId,
            String requestId) {
        GroupRole role = requireMember(actor, groupId);
        requireCanSend(actor, groupId, role);
        List<GroupMessage> existing = findMessage(actor, groupId, clientMessageId);
        if (!existing.isEmpty()) return existing.getFirst();
        Map<String, Object> group = jdbc.queryForMap("""
                SELECT last_sequence FROM group_chats
                WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE' FOR UPDATE
                """, actor.tenantId(), groupId);
        existing = findMessage(actor, groupId, clientMessageId);
        if (!existing.isEmpty()) return existing.getFirst();
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        fileAccess.require(actor, fileId, SecureFileAccess.Permission.FORWARD);
        fileAccess.grantFromConversation(actor, fileId, "GROUP", groupId, memberIds, requestId);
        long sequence = ((Number) group.get("last_sequence")).longValue() + 1;
        UUID messageId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO group_messages
                    (id, tenant_id, group_id, sender_user_id, client_message_id, sequence, message_type, content,
                     file_id)
                VALUES (?, ?, ?, ?, ?, ?, 'FILE', NULL, ?)
                """, messageId, actor.tenantId(), groupId, actor.userId(), clientMessageId, sequence, fileId);
        jdbc.update("UPDATE group_chats SET last_sequence = ?, updated_at = CURRENT_TIMESTAMP "
                + "WHERE tenant_id = ? AND id = ?", sequence, actor.tenantId(), groupId);
        jdbc.update("UPDATE group_members SET last_read_sequence = ? "
                + "WHERE tenant_id = ? AND group_id = ? AND user_id = ?",
                sequence, actor.tenantId(), groupId, actor.userId());
        GroupMessage message = jdbc.queryForObject("""
                SELECT m.tenant_id, m.id, m.group_id, m.sender_user_id, u.display_name sender_display_name,
                       m.client_message_id, m.sequence, m.message_type, m.content, m.file_id,
                       m.voice_duration_seconds, m.mention_all, m.reply_to_message_id, m.important,
                       m.edited_at, m.recalled_at, m.created_at
                FROM group_messages m JOIN identity_user_projection u ON u.id = m.sender_user_id AND u.tenant_id = m.tenant_id
                WHERE m.tenant_id = ? AND m.group_id = ? AND m.id = ?
                """, (rs, row) -> message(rs, actor.userId()), actor.tenantId(), groupId, messageId);
        audit(actor, "GROUP_FILE_MESSAGE_SENT", messageId, requestId);
        memberIds.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId,
                "group.message.created", forViewer(message, userId),
                eventKey("group.message.created", messageId, userId)));
        return message;
    }

    @Transactional
    public GroupMessage sendVoice(AuthPrincipal actor, UUID groupId, UUID clientMessageId, UUID fileId,
            int durationSeconds, String requestId) {
        requireVoiceDuration(durationSeconds);
        GroupRole role = requireMember(actor, groupId);
        requireCanSend(actor, groupId, role);
        List<GroupMessage> existing = findMessage(actor, groupId, clientMessageId);
        if (!existing.isEmpty()) return existing.getFirst();
        Map<String, Object> group = jdbc.queryForMap("""
                SELECT last_sequence FROM group_chats
                WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE' FOR UPDATE
                """, actor.tenantId(), groupId);
        existing = findMessage(actor, groupId, clientMessageId);
        if (!existing.isEmpty()) return existing.getFirst();
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        SecureFileAccess.FileDescriptor file = fileAccess.require(actor, fileId, SecureFileAccess.Permission.FORWARD);
        requireVoiceFile(file);
        fileAccess.grantFromConversation(actor, fileId, "GROUP", groupId, memberIds, requestId);
        long sequence = ((Number) group.get("last_sequence")).longValue() + 1;
        UUID messageId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO group_messages
                    (id, tenant_id, group_id, sender_user_id, client_message_id, sequence, message_type, content,
                     file_id, voice_duration_seconds)
                VALUES (?, ?, ?, ?, ?, ?, 'VOICE', NULL, ?, ?)
                """, messageId, actor.tenantId(), groupId, actor.userId(), clientMessageId, sequence, fileId,
                durationSeconds);
        jdbc.update("UPDATE group_chats SET last_sequence = ?, updated_at = CURRENT_TIMESTAMP "
                + "WHERE tenant_id = ? AND id = ?", sequence, actor.tenantId(), groupId);
        jdbc.update("UPDATE group_members SET last_read_sequence = ? "
                + "WHERE tenant_id = ? AND group_id = ? AND user_id = ?", sequence, actor.tenantId(), groupId,
                actor.userId());
        GroupMessage message = requireMessage(actor, groupId, messageId);
        audit(actor, "GROUP_VOICE_MESSAGE_SENT", messageId, requestId);
        memberIds.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId,
                "group.message.created", forViewer(message, userId),
                eventKey("group.message.created", messageId, userId)));
        return message;
    }

    @Transactional
    public VoiceHeardReceipt markVoiceHeard(AuthPrincipal actor, UUID groupId, UUID messageId, String requestId) {
        GroupMessage message = requireMessage(actor, groupId, messageId);
        if (!"VOICE".equals(message.messageType()) || message.recalledAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前消息不是可播放语音");
        }
        if (!actor.userId().equals(message.senderUserId())) {
            int inserted = jdbc.update("""
                    INSERT INTO voice_message_heard_receipts
                        (tenant_id, conversation_type, conversation_id, message_id, user_id)
                    VALUES (?, 'GROUP', ?, ?, ?) ON CONFLICT DO NOTHING
                    """, actor.tenantId(), groupId, messageId, actor.userId());
            if (inserted == 1) audit(actor, "GROUP_VOICE_MESSAGE_HEARD", messageId, requestId);
        }
        Instant heardAt = jdbc.query("""
                SELECT heard_at FROM voice_message_heard_receipts
                WHERE tenant_id = ? AND conversation_type = 'GROUP' AND message_id = ? AND user_id = ?
                """, (rs, row) -> rs.getTimestamp("heard_at").toInstant(), actor.tenantId(), messageId,
                actor.userId()).stream().findFirst().orElseGet(Instant::now);
        return new VoiceHeardReceipt(messageId, actor.userId(), heardAt);
    }

    @Transactional
    public GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
            boolean mentionAll, List<UUID> requestedMentionUserIds, String requestId) {
        return send(actor, groupId, clientMessageId, content, mentionAll, requestedMentionUserIds, null, false,
                null, requestId);
    }

    @Transactional
    public GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
            boolean mentionAll, List<UUID> requestedMentionUserIds, UUID replyToMessageId, boolean important,
            String deliveryReason, String requestId) {
        GroupRole role = requireMember(actor, groupId);
        requireCanSend(actor, groupId, role);
        if (important && role == GroupRole.MEMBER && !actor.isTenantAdmin()) {
            throw forbidden("仅群主、群管理员或企业管理员可以发起受控重要通知");
        }
        String normalizedReason = normalizeDeliveryReason(important, deliveryReason);
        if (important) requireControlledDeliveryFrequency(actor, groupId);
        if (replyToMessageId != null) requireMessage(actor, groupId, replyToMessageId);
        if (mentionAll && role == GroupRole.MEMBER) {
            throw forbidden("只有群主或管理员可以提醒所有人");
        }
        LinkedHashSet<UUID> mentionUserIds = new LinkedHashSet<>(requestedMentionUserIds);
        if (mentionUserIds.size() != requestedMentionUserIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "@提醒目标不能重复");
        }
        requireGroupMembers(actor, groupId, mentionUserIds);
        List<GroupMessage> existing = findMessage(actor, groupId, clientMessageId);
        if (!existing.isEmpty()) {
            return existing.getFirst();
        }
        Map<String, Object> group = jdbc.queryForMap("""
                SELECT last_sequence FROM group_chats
                WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE' FOR UPDATE
                """, actor.tenantId(), groupId);
        existing = findMessage(actor, groupId, clientMessageId);
        if (!existing.isEmpty()) {
            return existing.getFirst();
        }
        long sequence = ((Number) group.get("last_sequence")).longValue() + 1;
        UUID messageId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO group_messages
                    (id, tenant_id, group_id, sender_user_id, client_message_id, sequence, message_type, content,
                     mention_all, reply_to_message_id, important)
                VALUES (?, ?, ?, ?, ?, ?, 'TEXT', ?, ?, ?, ?)
                """, messageId, actor.tenantId(), groupId, actor.userId(), clientMessageId, sequence, content.trim(),
                mentionAll, replyToMessageId, important);
        mentionUserIds.forEach(userId -> jdbc.update("""
                INSERT INTO group_message_mentions (tenant_id, message_id, mentioned_user_id) VALUES (?, ?, ?)
                """, actor.tenantId(), messageId, userId));
        jdbc.update("UPDATE group_chats SET last_sequence = ?, updated_at = CURRENT_TIMESTAMP "
                + "WHERE tenant_id = ? AND id = ?", sequence, actor.tenantId(), groupId);
        jdbc.update("UPDATE group_members SET last_read_sequence = ? "
                + "WHERE tenant_id = ? AND group_id = ? AND user_id = ?",
                sequence, actor.tenantId(), groupId, actor.userId());
        GroupMessage message = jdbc.queryForObject("""
                SELECT m.tenant_id, m.id, m.group_id, m.sender_user_id, u.display_name sender_display_name,
                       m.client_message_id, m.sequence, m.message_type, m.content, m.file_id,
                       m.voice_duration_seconds, m.mention_all, m.reply_to_message_id, m.important,
                       m.edited_at, m.recalled_at, m.created_at
                FROM group_messages m JOIN identity_user_projection u ON u.id = m.sender_user_id AND u.tenant_id = m.tenant_id
                WHERE m.tenant_id = ? AND m.group_id = ? AND m.id = ?
                """, (rs, row) -> message(rs, actor.userId()), actor.tenantId(), groupId, messageId);
        audit(actor, "GROUP_MESSAGE_SENT", messageId, requestId);
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        memberIds.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId,
                "group.message.created", forViewer(message, userId),
                eventKey("group.message.created", messageId, userId)));
        LinkedHashSet<UUID> notificationUsers = new LinkedHashSet<>(mentionUserIds);
        if (mentionAll) notificationUsers.addAll(memberIds);
        notificationUsers.remove(actor.userId());
        if (important) notificationUsers.addAll(memberIds);
        notificationUsers.remove(actor.userId());
        notificationUsers.forEach(userId -> notificationPublisher.publish(actor.tenantId(), userId,
                important ? "GROUP_MENTION_ALL" : mentionAll ? "GROUP_MENTION_ALL" : "GROUP_MENTION",
                actor.userId(), "MESSAGE", messageId,
                notificationPreview(actor.tenantId(), groupId, userId, content.trim())));
        if (important) auditControlledDelivery(actor, messageId, normalizedReason, notificationUsers.size(), requestId);
        return message;
    }

    private String normalizeDeliveryReason(boolean important, String deliveryReason) {
        String normalized = deliveryReason == null ? "" : deliveryReason.trim();
        if (important && (normalized.length() < 2 || normalized.length() > 200)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "受控重要通知必须填写 2 至 200 字业务原因");
        }
        return normalized;
    }

    private void auditControlledDelivery(AuthPrincipal actor, UUID messageId, String reason, int recipientCount,
            String requestId) {
        auditLog.append(actor, "GROUP_CONTROLLED_IMPORTANT_SENT", "GROUP_MESSAGE", messageId.toString(), requestId,
                Map.of("reason", reason, "recipientCount", recipientCount));
    }

    private void requireControlledDeliveryFrequency(AuthPrincipal actor, UUID groupId) {
        Integer recent = jdbc.queryForObject("""
                SELECT COUNT(*) FROM group_messages
                WHERE tenant_id = ? AND group_id = ? AND sender_user_id = ? AND important = TRUE
                  AND created_at >= CURRENT_TIMESTAMP - INTERVAL '10 minutes'
                """, Integer.class, actor.tenantId(), groupId, actor.userId());
        if (recent != null && recent >= 3) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "同一发起人在同一群 10 分钟内最多发送 3 条受控重要通知");
        }
    }

    @Transactional
    public GroupMessage editMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String content,
            String requestId) {
        Map<String, Object> current = requireOwnedMessage(actor, groupId, messageId);
        MessagePolicy policy = policy(actor);
        if (!policy.editEnabled()) throw forbidden("企业已关闭消息编辑");
        Instant createdAt = ((java.sql.Timestamp) current.get("created_at")).toInstant();
        if (createdAt.plusSeconds(policy.editMinutes() * 60L).isBefore(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "消息已超过编辑时限");
        }
        if (current.get("recalled_at") != null || !"TEXT".equals(current.get("message_type"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前消息不能编辑");
        }
        jdbc.update("""
                INSERT INTO message_edit_history
                    (id, tenant_id, conversation_type, conversation_id, message_id, editor_user_id, previous_content)
                VALUES (?, ?, 'GROUP', ?, ?, ?, ?)
                """, UUID.randomUUID(), actor.tenantId(), groupId, messageId, actor.userId(), current.get("content"));
        jdbc.update("UPDATE group_messages SET content = ?, edited_at = CURRENT_TIMESTAMP "
                + "WHERE tenant_id = ? AND group_id = ? AND id = ?",
                content.trim(), actor.tenantId(), groupId, messageId);
        audit(actor, "GROUP_MESSAGE_EDITED", messageId, requestId);
        GroupMessage edited = requireMessage(actor, groupId, messageId);
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        memberIds.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId,
                "group.message.updated", edited,
                eventKey("group.message.updated", edited.editedAt(), messageId, userId)));
        return edited;
    }

    @Transactional
    public GroupMessage recallMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String requestId) {
        Map<String, Object> current = requireOwnedMessage(actor, groupId, messageId);
        MessagePolicy policy = policy(actor);
        Instant createdAt = ((java.sql.Timestamp) current.get("created_at")).toInstant();
        if (createdAt.plusSeconds(policy.recallMinutes() * 60L).isBefore(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "消息已超过撤回时限");
        }
        jdbc.update("UPDATE group_messages SET recalled_at = COALESCE(recalled_at, CURRENT_TIMESTAMP) "
                + "WHERE tenant_id = ? AND group_id = ? AND id = ?",
                actor.tenantId(), groupId, messageId);
        audit(actor, "GROUP_MESSAGE_RECALLED", messageId, requestId);
        GroupMessage recalled = requireMessage(actor, groupId, messageId);
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        memberIds.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId,
                "group.message.recalled", recalled, eventKey("group.message.recalled", messageId, userId)));
        return recalled;
    }

    @Transactional
    public void favoriteMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String requestId) {
        requireMessage(actor, groupId, messageId);
        jdbc.update("""
                INSERT INTO message_favorites (tenant_id, user_id, conversation_type, conversation_id, message_id)
                VALUES (?, ?, 'GROUP', ?, ?) ON CONFLICT DO NOTHING
                """, actor.tenantId(), actor.userId(), groupId, messageId);
        audit(actor, "GROUP_MESSAGE_FAVORITED", messageId, requestId);
    }

    @Transactional
    public void unfavoriteMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String requestId) {
        requireMember(actor, groupId);
        jdbc.update("DELETE FROM message_favorites WHERE tenant_id = ? AND user_id = ? "
                + "AND conversation_type = 'GROUP' AND conversation_id = ? AND message_id = ?",
                actor.tenantId(), actor.userId(), groupId, messageId);
        audit(actor, "GROUP_MESSAGE_UNFAVORITED", messageId, requestId);
    }

    @Transactional
    public ImportantConfirmation confirmImportant(AuthPrincipal actor, UUID groupId, UUID messageId,
            String requestId) {
        GroupMessage message = requireMessage(actor, groupId, messageId);
        if (!message.important()) throw new ResponseStatusException(HttpStatus.CONFLICT, "消息未标记为重要");
        if (actor.userId().equals(message.senderUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "发送者无需确认自己发送的重要消息");
        }
        jdbc.update("""
                INSERT INTO important_message_confirmations
                    (tenant_id, conversation_type, conversation_id, message_id, user_id)
                VALUES (?, 'GROUP', ?, ?, ?) ON CONFLICT DO NOTHING
                """, actor.tenantId(), groupId, messageId, actor.userId());
        audit(actor, "GROUP_IMPORTANT_MESSAGE_CONFIRMED", messageId, requestId);
        return importantConfirmation(actor, groupId, messageId);
    }

    public ImportantConfirmation importantConfirmation(AuthPrincipal actor, UUID groupId, UUID messageId) {
        GroupRole role = requireMember(actor, groupId);
        GroupMessage message = requireMessage(actor, groupId, messageId);
        if (!message.important()) throw new ResponseStatusException(HttpStatus.CONFLICT, "消息未标记为重要");
        boolean canSeeDetails = role != GroupRole.MEMBER || actor.isTenantAdmin();
        List<UUID> confirmed = jdbc.queryForList("SELECT user_id FROM important_message_confirmations WHERE "
                + "tenant_id = ? AND conversation_type = 'GROUP' AND message_id = ?", UUID.class,
                actor.tenantId(), messageId);
        List<UUID> members = activeMemberIds(actor.tenantId(), groupId);
        members.remove(message.senderUserId());
        List<UUID> confirmedRecipients = members.stream().filter(confirmed::contains).toList();
        List<UUID> pending = canSeeDetails ? members.stream().filter(id -> !confirmedRecipients.contains(id)).toList()
                : List.of();
        return new ImportantConfirmation(messageId, confirmedRecipients.size(), members.size(),
                confirmedRecipients.contains(actor.userId()), pending);
    }

    @Override
    public List<GroupSearchHit> searchMessages(AuthPrincipal actor, String query, int limit, UUID groupId) {
        if (groupId != null) requireMember(actor, groupId);
        String keyword = query.trim();
        if (keyword.length() < 2 || keyword.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "搜索关键词长度应为 2 至 100 个字符");
        }
        return jdbc.query("""
                SELECT m.id, m.group_id, m.sender_user_id, m.content, m.created_at
                FROM group_messages m JOIN group_members gm
                  ON gm.tenant_id = m.tenant_id AND gm.group_id = m.group_id
                JOIN group_chats g ON g.tenant_id = m.tenant_id AND g.id = m.group_id
                WHERE m.tenant_id = ? AND gm.user_id = ? AND g.status = 'ACTIVE'
                  AND m.group_id = COALESCE(CAST(? AS uuid), m.group_id)
                  AND m.message_type = 'TEXT' AND m.recalled_at IS NULL AND m.content ILIKE ?
                ORDER BY m.created_at DESC, m.id DESC LIMIT ?
                """, (rs, row) -> new GroupSearchHit(rs.getObject("id", UUID.class),
                        rs.getObject("group_id", UUID.class), rs.getObject("sender_user_id", UUID.class),
                        rs.getString("content"), rs.getTimestamp("created_at").toInstant()), actor.tenantId(),
                actor.userId(), groupId, "%" + keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%",
                Math.max(1, Math.min(limit, 100)));
    }

    @Override
    public List<GroupFavorite> favorites(AuthPrincipal actor, int limit, UUID groupId) {
        if (groupId != null) requireMember(actor, groupId);
        return jdbc.query("""
                SELECT m.id message_id, m.group_id, m.sender_user_id, m.message_type, m.file_id,
                       m.recalled_at, m.content, f.created_at
                FROM message_favorites f JOIN group_messages m
                  ON m.tenant_id = f.tenant_id AND m.id = f.message_id
                JOIN group_members gm ON gm.tenant_id = m.tenant_id AND gm.group_id = m.group_id
                  AND gm.user_id = f.user_id
                JOIN group_chats g ON g.tenant_id = m.tenant_id AND g.id = m.group_id AND g.status = 'ACTIVE'
                WHERE f.tenant_id = ? AND f.user_id = ? AND f.conversation_type = 'GROUP'
                  AND m.group_id = COALESCE(CAST(? AS uuid), m.group_id)
                ORDER BY f.created_at DESC, m.id DESC LIMIT ?
                """, (rs, row) -> new GroupFavorite(rs.getObject("message_id", UUID.class),
                        rs.getObject("group_id", UUID.class), rs.getObject("sender_user_id", UUID.class),
                        rs.getString("message_type"), rs.getObject("file_id", UUID.class),
                        rs.getTimestamp("recalled_at") == null ? rs.getString("content") : null,
                        rs.getTimestamp("recalled_at") != null, rs.getTimestamp("created_at").toInstant()),
                actor.tenantId(), actor.userId(), groupId, Math.max(1, Math.min(limit, 200)));
    }

    @Override
    @Transactional
    public int redactExpired(UUID tenantId, Instant cutoff) {
        return jdbc.update("""
                UPDATE group_messages
                SET content = CASE WHEN message_type = 'TEXT' THEN '[已按企业留存策略清理]' ELSE NULL END,
                    recalled_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND created_at < ? AND recalled_at IS NULL AND important = FALSE
                  AND NOT EXISTS (SELECT 1 FROM important_message_confirmations c
                    WHERE c.tenant_id = group_messages.tenant_id AND c.conversation_type = 'GROUP'
                      AND c.message_id = group_messages.id)
                """, tenantId, java.sql.Timestamp.from(cutoff));
    }

    @Override
    public List<MessageSnapshot> snapshots(AuthPrincipal actor, UUID groupId, List<UUID> messageIds) {
        requireMember(actor, groupId);
        if (messageIds.isEmpty() || messageIds.size() > 50 || messageIds.stream().distinct().count() != messageIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "转发消息数量应为 1 至 50 且不能重复");
        }
        List<MessageSnapshot> result = new java.util.ArrayList<>();
        for (UUID id : messageIds) {
            result.add(jdbc.query("""
                    SELECT m.id, m.sender_user_id, u.display_name, m.message_type, m.content, m.recalled_at,
                           m.created_at FROM group_messages m JOIN identity_user_projection u
                      ON u.tenant_id = m.tenant_id AND u.id = m.sender_user_id
                    WHERE m.tenant_id = ? AND m.group_id = ? AND m.id = ?
                    """, (rs, row) -> new MessageSnapshot(rs.getObject("id", UUID.class),
                            rs.getObject("sender_user_id", UUID.class), rs.getString("display_name"),
                            rs.getString("message_type"), rs.getTimestamp("recalled_at") == null
                                    ? safeForwardContent(rs.getString("message_type"), rs.getString("content"))
                                    : "[已撤回消息]", rs.getTimestamp("created_at").toInstant()),
                    actor.tenantId(), groupId, id).stream().findFirst().orElseThrow(this::notFound));
        }
        return result;
    }

    @Override
    @Transactional
    public UUID sendForwarded(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String safeContent,
            String requestId) {
        return send(actor, groupId, clientMessageId, safeContent, false, List.of(), null, false, null, requestId).id();
    }

    private String safeForwardContent(String type, String content) {
        return switch (type) {
            case "TEXT" -> content;
            case "VOICE" -> "[语音消息，需在原会话按权限播放]";
            default -> "[文件消息，需在原会话按权限访问]";
        };
    }

    private void requireCanSend(AuthPrincipal actor, UUID groupId, GroupRole role) {
        Map<String, Object> policy = jdbc.queryForMap("""
                SELECT g.mute_all, gm.muted_until FROM group_chats g
                JOIN group_members gm ON gm.tenant_id = g.tenant_id AND gm.group_id = g.id
                WHERE g.tenant_id = ? AND g.id = ? AND gm.user_id = ?
                """, actor.tenantId(), groupId, actor.userId());
        if (role == GroupRole.MEMBER && Boolean.TRUE.equals(policy.get("mute_all"))) {
            throw forbidden("当前群聊已开启全员禁言");
        }
        Instant mutedUntil = policy.get("muted_until") == null ? null
                : ((java.sql.Timestamp) policy.get("muted_until")).toInstant();
        if (role == GroupRole.MEMBER && mutedUntil != null && mutedUntil.isAfter(Instant.now())) {
            throw forbidden("你已被禁言");
        }
    }

    @Transactional
    public ReadReceipt markRead(AuthPrincipal actor, UUID groupId, long sequence, String requestId) {
        requireMember(actor, groupId);
        Long lastSequence = jdbc.queryForObject("SELECT last_sequence FROM group_chats WHERE tenant_id = ? AND id = ?",
                Long.class, actor.tenantId(), groupId);
        long bounded = Math.min(Math.max(sequence, 0), lastSequence == null ? 0 : lastSequence);
        jdbc.update("""
                UPDATE group_members SET last_read_sequence = GREATEST(last_read_sequence, ?)
                WHERE tenant_id = ? AND group_id = ? AND user_id = ?
                """, bounded, actor.tenantId(), groupId, actor.userId());
        long effective = jdbc.queryForObject("SELECT last_read_sequence FROM group_members "
                + "WHERE tenant_id = ? AND group_id = ? AND user_id = ?",
                Long.class, actor.tenantId(), groupId, actor.userId());
        audit(actor, "GROUP_MESSAGES_READ", groupId, requestId);
        return new ReadReceipt(groupId, actor.userId(), effective);
    }

    @Transactional
    public GroupSummary updateProfile(AuthPrincipal actor, UUID groupId, String name, String description,
            String requestId) {
        requireManager(actor, groupId);
        jdbc.update("""
                UPDATE group_chats SET name = ?, description = ?, updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND id = ?
                """, name.trim(), description.trim(), actor.tenantId(), groupId);
        audit(actor, "GROUP_PROFILE_CHANGED", groupId, requestId);
        publishGroupChanged(actor.tenantId(), groupId, requestId);
        return summary(actor, groupId);
    }

    @Transactional
    public GroupSummary updatePolicy(AuthPrincipal actor, UUID groupId, boolean muteAll,
            MemberListVisibility memberListVisibility, String confirmation, String requestId) {
        requireManager(actor, groupId);
        if (!"CONFIRM_GOVERNANCE_CHANGE".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "群治理设置变更需要显式确认");
        }
        jdbc.update("""
                UPDATE group_chats SET mute_all = ?, member_list_visibility = ?, updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND id = ?
                """, muteAll, memberListVisibility.name(), actor.tenantId(), groupId);
        audit(actor, "GROUP_POLICY_CHANGED", groupId, requestId);
        publishGroupChanged(actor.tenantId(), groupId, requestId);
        return summary(actor, groupId);
    }

    @Transactional
    public Member updateMemberMute(AuthPrincipal actor, UUID groupId, UUID userId, Instant mutedUntil,
            String confirmation, String requestId) {
        GroupRole actorRole = requireManager(actor, groupId);
        GroupRole targetRole = memberRole(actor.tenantId(), groupId, userId);
        if (targetRole == null) {
            throw notFound();
        }
        if (targetRole == GroupRole.OWNER || actor.userId().equals(userId)
                || actorRole == GroupRole.ADMIN && targetRole != GroupRole.MEMBER) {
            throw forbidden("无权修改该成员的禁言状态");
        }
        if (!"CONFIRM_MEMBER_MUTE".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "成员禁言变更需要显式确认");
        }
        jdbc.update("""
                UPDATE group_members SET muted_until = ?
                WHERE tenant_id = ? AND group_id = ? AND user_id = ?
                """, mutedUntil == null ? null : java.sql.Timestamp.from(mutedUntil), actor.tenantId(), groupId,
                userId);
        audit(actor, mutedUntil == null ? "GROUP_MEMBER_UNMUTED" : "GROUP_MEMBER_MUTED", groupId, requestId);
        publishGroupChanged(actor.tenantId(), groupId, requestId);
        return member(actor, groupId, userId);
    }

    @Transactional
    public GroupSummary updatePreference(AuthPrincipal actor, UUID groupId, boolean pinned, boolean muted,
            String draft, String requestId) {
        requireMember(actor, groupId);
        jdbc.update("""
                INSERT INTO conversation_preferences
                    (tenant_id, user_id, conversation_type, conversation_id, pinned, muted, draft, updated_at)
                VALUES (?, ?, 'GROUP', ?, ?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (tenant_id, user_id, conversation_type, conversation_id)
                DO UPDATE SET pinned = EXCLUDED.pinned, muted = EXCLUDED.muted, draft = EXCLUDED.draft,
                              updated_at = CURRENT_TIMESTAMP
                """, actor.tenantId(), actor.userId(), groupId, pinned, muted, draft);
        audit(actor, "GROUP_CONVERSATION_PREFERENCE_CHANGED", groupId, requestId);
        return summary(actor, groupId);
    }

    @Transactional
    public Announcement publishAnnouncement(AuthPrincipal actor, UUID groupId, String content, String requestId) {
        requireManager(actor, groupId);
        UUID announcementId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO group_announcements (id, tenant_id, group_id, content, published_by)
                VALUES (?, ?, ?, ?, ?)
                """, announcementId, actor.tenantId(), groupId, content.trim(), actor.userId());
        audit(actor, "GROUP_ANNOUNCEMENT_PUBLISHED", announcementId, requestId);
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        memberIds.stream().filter(userId -> !userId.equals(actor.userId())).forEach(userId ->
                notificationPublisher.publish(actor.tenantId(), userId, "GROUP_ANNOUNCEMENT", actor.userId(),
                        "ANNOUNCEMENT", announcementId));
        return announcement(actor, groupId, announcementId);
    }

    public Announcement latestAnnouncement(AuthPrincipal actor, UUID groupId) {
        requireMember(actor, groupId);
        List<UUID> ids = jdbc.queryForList("""
                SELECT id FROM group_announcements WHERE tenant_id = ? AND group_id = ?
                ORDER BY published_at DESC, id DESC LIMIT 1
                """, UUID.class, actor.tenantId(), groupId);
        return ids.isEmpty() ? null : announcement(actor, groupId, ids.getFirst());
    }

    @Transactional
    public Announcement confirmAnnouncement(AuthPrincipal actor, UUID groupId, UUID announcementId,
            String requestId) {
        requireMember(actor, groupId);
        announcement(actor, groupId, announcementId);
        jdbc.update("""
                INSERT INTO group_announcement_confirmations (tenant_id, announcement_id, user_id)
                VALUES (?, ?, ?) ON CONFLICT DO NOTHING
                """, actor.tenantId(), announcementId, actor.userId());
        audit(actor, "GROUP_ANNOUNCEMENT_CONFIRMED", announcementId, requestId);
        return announcement(actor, groupId, announcementId);
    }

    public List<GroupPoll> polls(AuthPrincipal actor, UUID groupId) {
        requireMember(actor, groupId);
        return jdbc.query("""
                SELECT p.id FROM group_polls p WHERE p.tenant_id = ? AND p.group_id = ?
                ORDER BY CASE WHEN p.status = 'OPEN' AND p.closes_at > CURRENT_TIMESTAMP THEN 0 ELSE 1 END,
                         p.created_at DESC, p.id DESC
                """, (rs, row) -> poll(actor, groupId, rs.getObject("id", UUID.class)), actor.tenantId(), groupId);
    }

    @Override
    public GroupWorkspaceSummary workspaceSummary(AuthPrincipal actor, UUID groupId) {
        requireMember(actor, groupId);
        return workspaceReader.read(actor, groupId);
    }

    @Transactional
    public GroupPoll createPoll(AuthPrincipal actor, UUID groupId, String title, String description,
            PollType pollType, int maxChoices, boolean anonymous, Instant closesAt, List<String> options,
            String requestId) {
        return createPoll(actor, groupId, title, description, pollType, maxChoices, anonymous, closesAt,
                options, PollResultVisibility.ALWAYS, requestId);
    }

    @Transactional
    public GroupPoll createPoll(AuthPrincipal actor, UUID groupId, String title, String description,
            PollType pollType, int maxChoices, boolean anonymous, Instant closesAt, List<String> options,
            PollResultVisibility resultVisibility, String requestId) {
        requireManager(actor, groupId);
        PollResultVisibility visibility = resultVisibility == null ? PollResultVisibility.ALWAYS : resultVisibility;
        if (!closesAt.isAfter(Instant.now().plusSeconds(60))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "投票截止时间至少晚于当前时间 1 分钟");
        }
        if (closesAt.isAfter(Instant.now().plusSeconds(90L * 24 * 60 * 60))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "投票期限不能超过 90 天");
        }
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String option : options) {
            String label = option.trim();
            if (!normalized.add(label)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "投票选项不能重复");
        }
        int effectiveMaxChoices = pollType == PollType.SINGLE ? 1 : maxChoices;
        if (effectiveMaxChoices < 1 || effectiveMaxChoices > normalized.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "多选上限必须在选项数量范围内");
        }
        UUID pollId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO group_polls
                    (id, tenant_id, group_id, created_by, title, description, poll_type, max_choices,
                     anonymous, closes_at, result_visibility)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, pollId, actor.tenantId(), groupId, actor.userId(), title.trim(), description.trim(),
                pollType.name(), effectiveMaxChoices, anonymous, java.sql.Timestamp.from(closesAt), visibility.name());
        int order = 0;
        for (String option : normalized) {
            jdbc.update("""
                    INSERT INTO group_poll_options (id, tenant_id, poll_id, label, sort_order)
                    VALUES (?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), actor.tenantId(), pollId, option, order++);
        }
        audit(actor, "GROUP_POLL_CREATED", pollId, requestId);
        return poll(actor, groupId, pollId);
    }

    @Transactional
    public GroupPoll votePoll(AuthPrincipal actor, UUID groupId, UUID pollId, List<UUID> optionIds,
            String requestId) {
        requireMember(actor, groupId);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT poll_type, max_choices, status, closes_at FROM group_polls
                WHERE tenant_id = ? AND group_id = ? AND id = ? FOR UPDATE
                """, actor.tenantId(), groupId, pollId);
        if (rows.isEmpty()) throw notFound();
        Map<String, Object> row = rows.getFirst();
        Instant closesAt = ((java.sql.Timestamp) row.get("closes_at")).toInstant();
        if (!"OPEN".equals(row.get("status")) || !closesAt.isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "投票已截止或关闭");
        }
        LinkedHashSet<UUID> selected = new LinkedHashSet<>(optionIds);
        int maxChoices = ((Number) row.get("max_choices")).intValue();
        if (selected.size() != optionIds.size() || selected.size() > maxChoices
                || "SINGLE".equals(row.get("poll_type")) && selected.size() != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "投票选择数量不符合规则");
        }
        Integer valid = jdbc.queryForObject("""
                SELECT COUNT(*) FROM group_poll_options WHERE tenant_id = ? AND poll_id = ? AND id = ANY (?::uuid[])
                """, Integer.class, actor.tenantId(), pollId, uuidArray(selected));
        if (valid == null || valid != selected.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "包含不属于该投票的选项");
        }
        jdbc.update("DELETE FROM group_poll_votes WHERE tenant_id = ? AND poll_id = ? AND user_id = ?",
                actor.tenantId(), pollId, actor.userId());
        selected.forEach(optionId -> jdbc.update("""
                INSERT INTO group_poll_votes (tenant_id, poll_id, option_id, user_id)
                VALUES (?, ?, ?, ?)
                """, actor.tenantId(), pollId, optionId, actor.userId()));
        audit(actor, "GROUP_POLL_VOTED", pollId, requestId);
        return poll(actor, groupId, pollId);
    }

    @Transactional
    public GroupPoll closePoll(AuthPrincipal actor, UUID groupId, UUID pollId, String confirmation,
            String requestId) {
        requireManager(actor, groupId);
        if (!"CLOSE_GROUP_POLL".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "关闭投票需要显式确认");
        }
        int updated = jdbc.update("""
                UPDATE group_polls SET status = 'CLOSED', closed_by = ?, closed_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND group_id = ? AND id = ? AND status = 'OPEN'
                """, actor.userId(), actor.tenantId(), groupId, pollId);
        if (updated == 0) poll(actor, groupId, pollId);
        audit(actor, "GROUP_POLL_CLOSED", pollId, requestId);
        return poll(actor, groupId, pollId);
    }

    private GroupPoll poll(AuthPrincipal actor, UUID groupId, UUID pollId) {
        GroupRole role = requireMember(actor, groupId);
        return jdbc.query("""
                SELECT p.id, p.group_id, p.created_by, u.display_name, p.title, p.description, p.poll_type,
                       p.max_choices, p.anonymous, p.status, p.closes_at, p.closed_at, p.result_visibility,
                       COUNT(DISTINCT v.user_id) participant_count, BOOL_OR(v.user_id = ?) voted_by_me
                FROM group_polls p JOIN identity_user_projection u
                  ON u.tenant_id = p.tenant_id AND u.id = p.created_by
                LEFT JOIN group_poll_votes v ON v.tenant_id = p.tenant_id AND v.poll_id = p.id
                WHERE p.tenant_id = ? AND p.group_id = ? AND p.id = ?
                GROUP BY p.id, u.display_name
                """, (rs, row) -> {
                    String status = effectivePollStatus(rs.getString("status"), rs.getTimestamp("closes_at").toInstant());
                    PollResultVisibility visibility = PollResultVisibility.valueOf(rs.getString("result_visibility"));
                    boolean visible = visibility.visible(rs.getBoolean("voted_by_me"), !"OPEN".equals(status));
                    return new GroupPoll(rs.getObject("id", UUID.class),
                        rs.getObject("group_id", UUID.class), rs.getObject("created_by", UUID.class),
                        rs.getString("display_name"), rs.getString("title"), rs.getString("description"),
                        PollType.valueOf(rs.getString("poll_type")), rs.getInt("max_choices"),
                        rs.getBoolean("anonymous"), status,
                        rs.getTimestamp("closes_at").toInstant(), instant(rs, "closed_at"),
                        rs.getInt("participant_count"), role != GroupRole.MEMBER,
                        pollOptions(actor, pollId, visible), visibility, visible);
                }, actor.userId(), actor.tenantId(), groupId, pollId).stream().findFirst()
                .orElseThrow(this::notFound);
    }

    private List<PollOption> pollOptions(AuthPrincipal actor, UUID pollId, boolean resultsVisible) {
        return jdbc.query("""
                SELECT o.id, o.label, o.sort_order, COUNT(v.user_id) vote_count,
                       BOOL_OR(v.user_id = ?) selected_by_me
                FROM group_poll_options o LEFT JOIN group_poll_votes v
                  ON v.tenant_id = o.tenant_id AND v.poll_id = o.poll_id AND v.option_id = o.id
                WHERE o.tenant_id = ? AND o.poll_id = ?
                GROUP BY o.id ORDER BY o.sort_order, o.id
                """, (rs, row) -> new PollOption(rs.getObject("id", UUID.class), rs.getString("label"),
                        rs.getInt("sort_order"), resultsVisible ? rs.getInt("vote_count") : null, rs.getBoolean("selected_by_me")),
                actor.userId(), actor.tenantId(), pollId);
    }

    private String effectivePollStatus(String status, Instant closesAt) {
        return "OPEN".equals(status) && !closesAt.isAfter(Instant.now()) ? "EXPIRED" : status;
    }

    public List<GroupCheckIn> checkIns(AuthPrincipal actor, UUID groupId) {
        requireMember(actor, groupId);
        return jdbc.query("""
                SELECT id FROM group_check_ins WHERE tenant_id = ? AND group_id = ?
                ORDER BY CASE WHEN status = 'OPEN' AND ends_at > CURRENT_TIMESTAMP THEN 0 ELSE 1 END,
                         created_at DESC, id DESC
                """, (rs, row) -> checkIn(actor, groupId, rs.getObject("id", UUID.class)),
                actor.tenantId(), groupId);
    }

    @Transactional
    public GroupCheckIn createCheckIn(AuthPrincipal actor, UUID groupId, String title, String purposeNotice,
            double latitude, double longitude, int radiusMeters, Instant startsAt, Instant endsAt,
            String requestId) {
        requireManager(actor, groupId);
        validateCoordinates(latitude, longitude);
        if (radiusMeters < 20 || radiusMeters > 5000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "签到范围必须在 20 至 5000 米之间");
        }
        Instant now = Instant.now();
        if (!endsAt.isAfter(startsAt) || !endsAt.isAfter(now.plusSeconds(60))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "签到结束时间必须晚于开始时间和当前时间");
        }
        if (startsAt.isBefore(now.minusSeconds(300)) || endsAt.isAfter(now.plusSeconds(30L * 24 * 60 * 60))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "签到时间范围不合法");
        }
        UUID checkInId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO group_check_ins
                    (id, tenant_id, group_id, created_by, title, purpose_notice, latitude, longitude,
                     radius_meters, starts_at, ends_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, checkInId, actor.tenantId(), groupId, actor.userId(), title.trim(), purposeNotice.trim(),
                BigDecimal.valueOf(latitude), BigDecimal.valueOf(longitude), radiusMeters,
                java.sql.Timestamp.from(startsAt), java.sql.Timestamp.from(endsAt));
        audit(actor, "GROUP_CHECK_IN_CREATED", checkInId, requestId);
        return checkIn(actor, groupId, checkInId);
    }

    @Transactional
    public GroupCheckIn submitCheckIn(AuthPrincipal actor, UUID groupId, UUID checkInId, double latitude,
            double longitude, double accuracyMeters, boolean purposeAcknowledged, String requestId) {
        requireMember(actor, groupId);
        if (!purposeAcknowledged) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先确认定位用途告知");
        }
        validateCoordinates(latitude, longitude);
        if (!Double.isFinite(accuracyMeters) || accuracyMeters < 0 || accuracyMeters > 5000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "定位精度不合法");
        }
        Map<String, Object> row = requireWritableCheckIn(actor, groupId, checkInId);
        Instant now = Instant.now();
        Instant startsAt = ((java.sql.Timestamp) row.get("starts_at")).toInstant();
        Instant endsAt = ((java.sql.Timestamp) row.get("ends_at")).toInstant();
        if (now.isBefore(startsAt) || !now.isBefore(endsAt)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前不在签到时间范围内");
        }
        double targetLatitude = ((BigDecimal) row.get("latitude")).doubleValue();
        double targetLongitude = ((BigDecimal) row.get("longitude")).doubleValue();
        double distance = distanceMeters(targetLatitude, targetLongitude, latitude, longitude);
        int radius = ((Number) row.get("radius_meters")).intValue();
        if (distance > radius + Math.min(accuracyMeters, 100)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前位置不在签到范围内");
        }
        jdbc.update("""
                INSERT INTO group_check_in_records
                    (tenant_id, check_in_id, user_id, method, latitude, longitude, accuracy_meters,
                     distance_meters, signed_at)
                VALUES (?, ?, ?, 'LOCATION', ?, ?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (tenant_id, check_in_id, user_id) DO NOTHING
                """, actor.tenantId(), checkInId, actor.userId(), BigDecimal.valueOf(latitude),
                BigDecimal.valueOf(longitude), BigDecimal.valueOf(accuracyMeters), BigDecimal.valueOf(distance));
        audit(actor, "GROUP_CHECK_IN_SUBMITTED", checkInId, requestId);
        return checkIn(actor, groupId, checkInId);
    }

    @Transactional
    public GroupCheckIn requestCheckInMakeup(AuthPrincipal actor, UUID groupId, UUID checkInId, String reason,
            String requestId) {
        requireMember(actor, groupId);
        GroupCheckIn current = checkIn(actor, groupId, checkInId);
        if (current.signedByMe()) return current;
        if (Instant.now().isBefore(current.endsAt())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "签到结束后才能申请补签");
        }
        UUID makeupId = UUID.randomUUID();
        int inserted = jdbc.update("""
                INSERT INTO group_check_in_makeup_requests
                    (id, tenant_id, check_in_id, requester_user_id, reason)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, check_in_id, requester_user_id) WHERE status = 'PENDING' DO NOTHING
                """, makeupId, actor.tenantId(), checkInId, actor.userId(), reason.trim());
        if (inserted > 0) audit(actor, "GROUP_CHECK_IN_MAKEUP_REQUESTED", makeupId, requestId);
        return checkIn(actor, groupId, checkInId);
    }

    @Transactional
    public GroupCheckIn decideCheckInMakeup(AuthPrincipal actor, UUID groupId, UUID checkInId,
            UUID requestIdValue, boolean approve, String decisionNote, String requestId) {
        requireManager(actor, groupId);
        checkIn(actor, groupId, checkInId);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT requester_user_id, status FROM group_check_in_makeup_requests
                WHERE tenant_id = ? AND check_in_id = ? AND id = ? FOR UPDATE
                """, actor.tenantId(), checkInId, requestIdValue);
        if (rows.isEmpty()) throw notFound();
        if (!"PENDING".equals(rows.getFirst().get("status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "补签申请已处理");
        }
        UUID requester = (UUID) rows.getFirst().get("requester_user_id");
        jdbc.update("""
                UPDATE group_check_in_makeup_requests SET status = ?, decided_by = ?, decision_note = ?,
                    decided_at = CURRENT_TIMESTAMP WHERE tenant_id = ? AND id = ? AND status = 'PENDING'
                """, approve ? "APPROVED" : "REJECTED", actor.userId(), decisionNote.trim(), actor.tenantId(),
                requestIdValue);
        if (approve) {
            jdbc.update("""
                    INSERT INTO group_check_in_records
                        (tenant_id, check_in_id, user_id, method, signed_at, approved_request_id)
                    VALUES (?, ?, ?, 'MAKEUP', CURRENT_TIMESTAMP, ?)
                    ON CONFLICT (tenant_id, check_in_id, user_id) DO NOTHING
                    """, actor.tenantId(), checkInId, requester, requestIdValue);
        }
        audit(actor, approve ? "GROUP_CHECK_IN_MAKEUP_APPROVED" : "GROUP_CHECK_IN_MAKEUP_REJECTED",
                requestIdValue, requestId);
        return checkIn(actor, groupId, checkInId);
    }

    @Transactional
    public GroupCheckIn closeCheckIn(AuthPrincipal actor, UUID groupId, UUID checkInId, String confirmation,
            String requestId) {
        requireManager(actor, groupId);
        if (!"CLOSE_GROUP_CHECK_IN".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "关闭签到需要显式确认");
        }
        int updated = jdbc.update("""
                UPDATE group_check_ins SET status = 'CLOSED', closed_by = ?, closed_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND group_id = ? AND id = ? AND status = 'OPEN'
                """, actor.userId(), actor.tenantId(), groupId, checkInId);
        if (updated == 0) checkIn(actor, groupId, checkInId);
        audit(actor, "GROUP_CHECK_IN_CLOSED", checkInId, requestId);
        return checkIn(actor, groupId, checkInId);
    }

    public String exportCheckInCsv(AuthPrincipal actor, UUID groupId, UUID checkInId, String requestId) {
        requireManager(actor, groupId);
        GroupCheckIn value = checkIn(actor, groupId, checkInId);
        StringBuilder csv = new StringBuilder("\uFEFF用户名,签到方式,签到时间,距目标距离(米)\r\n");
        value.records().forEach(record -> csv.append(csvCell(record.displayName())).append(',')
                .append(csvCell("LOCATION".equals(record.method()) ? "定位签到" : "补签"))
                .append(',').append(csvCell(record.signedAt().toString())).append(',')
                .append(record.distanceMeters() == null ? "" : String.format(java.util.Locale.ROOT, "%.1f",
                        record.distanceMeters())).append("\r\n"));
        audit(actor, "GROUP_CHECK_IN_EXPORTED", checkInId, requestId);
        return csv.toString();
    }

    private GroupCheckIn checkIn(AuthPrincipal actor, UUID groupId, UUID checkInId) {
        GroupRole role = requireMember(actor, groupId);
        boolean canManage = role != GroupRole.MEMBER;
        return jdbc.query("""
                SELECT c.id, c.group_id, c.created_by, u.display_name, c.title, c.purpose_notice,
                       c.latitude, c.longitude, c.radius_meters, c.status, c.starts_at, c.ends_at, c.closed_at,
                       (SELECT COUNT(*) FROM group_check_in_records r WHERE r.tenant_id = c.tenant_id
                            AND r.check_in_id = c.id) signed_count,
                       (SELECT COUNT(*) FROM group_members gm WHERE gm.tenant_id = c.tenant_id
                            AND gm.group_id = c.group_id) member_count,
                       r.method my_method, r.signed_at my_signed_at,
                       (SELECT mr.status FROM group_check_in_makeup_requests mr WHERE mr.tenant_id = c.tenant_id
                            AND mr.check_in_id = c.id AND mr.requester_user_id = ?
                            ORDER BY mr.created_at DESC LIMIT 1) my_makeup_status
                FROM group_check_ins c JOIN identity_user_projection u
                  ON u.tenant_id = c.tenant_id AND u.id = c.created_by
                LEFT JOIN group_check_in_records r ON r.tenant_id = c.tenant_id AND r.check_in_id = c.id
                    AND r.user_id = ?
                WHERE c.tenant_id = ? AND c.group_id = ? AND c.id = ?
                """, (rs, row) -> new GroupCheckIn(rs.getObject("id", UUID.class),
                        rs.getObject("group_id", UUID.class), rs.getObject("created_by", UUID.class),
                        rs.getString("display_name"), rs.getString("title"), rs.getString("purpose_notice"),
                        canManage ? rs.getDouble("latitude") : null, canManage ? rs.getDouble("longitude") : null,
                        rs.getInt("radius_meters"),
                        effectiveCheckInStatus(rs.getString("status"), rs.getTimestamp("starts_at").toInstant(),
                                rs.getTimestamp("ends_at").toInstant()),
                        rs.getTimestamp("starts_at").toInstant(), rs.getTimestamp("ends_at").toInstant(),
                        instant(rs, "closed_at"), rs.getInt("signed_count"), rs.getInt("member_count"),
                        rs.getString("my_method") != null, rs.getString("my_method"), instant(rs, "my_signed_at"),
                        rs.getString("my_makeup_status"), canManage,
                        canManage ? checkInRecords(actor, checkInId) : List.of(),
                        canManage ? checkInMakeupRequests(actor, checkInId) : List.of()),
                actor.userId(), actor.userId(), actor.tenantId(), groupId, checkInId).stream().findFirst()
                .orElseThrow(this::notFound);
    }

    private List<CheckInRecord> checkInRecords(AuthPrincipal actor, UUID checkInId) {
        return jdbc.query("""
                SELECT r.user_id, u.display_name, r.method, r.signed_at, r.distance_meters
                FROM group_check_in_records r JOIN identity_user_projection u
                  ON u.tenant_id = r.tenant_id AND u.id = r.user_id
                WHERE r.tenant_id = ? AND r.check_in_id = ? ORDER BY r.signed_at, r.user_id
                """, (rs, row) -> new CheckInRecord(rs.getObject("user_id", UUID.class),
                        rs.getString("display_name"), rs.getString("method"),
                        rs.getTimestamp("signed_at").toInstant(), nullableDouble(rs, "distance_meters")),
                actor.tenantId(), checkInId);
    }

    private List<CheckInMakeupRequest> checkInMakeupRequests(AuthPrincipal actor, UUID checkInId) {
        return jdbc.query("""
                SELECT r.id, r.requester_user_id, u.display_name, r.reason, r.status, r.decision_note,
                       r.created_at, r.decided_at
                FROM group_check_in_makeup_requests r JOIN identity_user_projection u
                  ON u.tenant_id = r.tenant_id AND u.id = r.requester_user_id
                WHERE r.tenant_id = ? AND r.check_in_id = ? ORDER BY r.created_at DESC, r.id DESC
                """, (rs, row) -> new CheckInMakeupRequest(rs.getObject("id", UUID.class),
                        rs.getObject("requester_user_id", UUID.class), rs.getString("display_name"),
                        rs.getString("reason"), rs.getString("status"), rs.getString("decision_note"),
                        rs.getTimestamp("created_at").toInstant(), instant(rs, "decided_at")),
                actor.tenantId(), checkInId);
    }

    private Map<String, Object> requireWritableCheckIn(AuthPrincipal actor, UUID groupId, UUID checkInId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT status, starts_at, ends_at, latitude, longitude, radius_meters FROM group_check_ins
                WHERE tenant_id = ? AND group_id = ? AND id = ? FOR UPDATE
                """, actor.tenantId(), groupId, checkInId);
        if (rows.isEmpty()) throw notFound();
        if (!"OPEN".equals(rows.getFirst().get("status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "签到已关闭");
        }
        return rows.getFirst();
    }

    private String effectiveCheckInStatus(String status, Instant startsAt, Instant endsAt) {
        if (!"OPEN".equals(status)) return status;
        Instant now = Instant.now();
        if (now.isBefore(startsAt)) return "PENDING";
        return now.isBefore(endsAt) ? "OPEN" : "EXPIRED";
    }

    private void validateCoordinates(double latitude, double longitude) {
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude) || latitude < -90 || latitude > 90
                || longitude < -180 || longitude > 180) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "经纬度不合法");
        }
    }

    private double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double deltaPhi = Math.toRadians(lat2 - lat1);
        double deltaLambda = Math.toRadians(lon2 - lon1);
        double a = Math.sin(deltaPhi / 2) * Math.sin(deltaPhi / 2)
                + Math.cos(phi1) * Math.cos(phi2) * Math.sin(deltaLambda / 2) * Math.sin(deltaLambda / 2);
        return 6371000D * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }

    private String csvCell(String value) {
        return SpreadsheetCsvCell.encode(value);
    }

    public List<CollectionTask> collectionTasks(AuthPrincipal actor, UUID groupId) {
        requireMember(actor, groupId);
        return jdbc.query("""
                SELECT id FROM group_collection_tasks WHERE tenant_id = ? AND group_id = ?
                ORDER BY CASE WHEN status = 'OPEN' AND due_at > CURRENT_TIMESTAMP THEN 0 ELSE 1 END,
                         created_at DESC, id DESC
                """, (rs, row) -> collectionTask(actor, groupId, rs.getObject("id", UUID.class)),
                actor.tenantId(), groupId);
    }

    @Transactional
    public CollectionTask createCollectionTask(AuthPrincipal actor, UUID groupId, String title, String description,
            Instant dueAt, List<CollectionFieldInput> fields, String requestId) {
        requireManager(actor, groupId);
        if (!dueAt.isAfter(Instant.now().plusSeconds(60))
                || dueAt.isAfter(Instant.now().plusSeconds(180L * 24 * 60 * 60))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "资料收集截止时间不合法");
        }
        if (fields == null || fields.isEmpty() || fields.size() > 20) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "资料字段数量必须在 1 至 20 个之间");
        }
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        UUID taskId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO group_collection_tasks
                    (id, tenant_id, group_id, created_by, title, description, due_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, taskId, actor.tenantId(), groupId, actor.userId(), title.trim(), description.trim(),
                java.sql.Timestamp.from(dueAt));
        int order = 0;
        for (CollectionFieldInput field : fields) {
            String key = field.fieldKey() == null ? "" : field.fieldKey().trim().toLowerCase(java.util.Locale.ROOT);
            String label = field.label() == null ? "" : field.label().trim();
            String type = field.fieldType() == null ? "" : field.fieldType().trim().toUpperCase(java.util.Locale.ROOT);
            if (!key.matches("[a-z][a-z0-9_]{0,79}") || label.isEmpty() || label.length() > 120
                    || !Set.of("TEXT", "LONG_TEXT", "NUMBER", "DATE").contains(type) || !keys.add(key)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "资料字段定义不合法或重复");
            }
            jdbc.update("""
                    INSERT INTO group_collection_fields
                        (id, tenant_id, task_id, field_key, label, field_type, required, sort_order)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), actor.tenantId(), taskId, key, label, type, field.required(), order++);
        }
        audit(actor, "GROUP_COLLECTION_TASK_CREATED", taskId, requestId);
        return collectionTask(actor, groupId, taskId);
    }

    @Transactional
    public CollectionTask submitCollectionTask(AuthPrincipal actor, UUID groupId, UUID taskId,
            Map<String, String> values, String requestId) {
        requireMember(actor, groupId);
        List<Map<String, Object>> taskRows = jdbc.queryForList("""
                SELECT status, due_at FROM group_collection_tasks
                WHERE tenant_id = ? AND group_id = ? AND id = ? FOR UPDATE
                """, actor.tenantId(), groupId, taskId);
        if (taskRows.isEmpty()) throw notFound();
        if (!"OPEN".equals(taskRows.getFirst().get("status"))
                || !((java.sql.Timestamp) taskRows.getFirst().get("due_at")).toInstant().isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "资料收集已截止或关闭");
        }
        List<CollectionField> fields = collectionFields(actor, taskId);
        LinkedHashSet<String> allowed = new LinkedHashSet<>();
        Map<String, String> normalized = new java.util.LinkedHashMap<>();
        for (CollectionField field : fields) {
            allowed.add(field.fieldKey());
            String value = values.getOrDefault(field.fieldKey(), "").trim();
            if (field.required() && value.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field.label() + "不能为空");
            }
            if (value.length() > ("LONG_TEXT".equals(field.fieldType()) ? 4000 : 500)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field.label() + "内容过长");
            }
            if (!value.isEmpty()) validateCollectionValue(field, value);
            normalized.put(field.fieldKey(), value);
        }
        if (!allowed.containsAll(values.keySet())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "包含未定义的资料字段");
        }
        jdbc.update("""
                INSERT INTO group_collection_submissions
                    (id, tenant_id, task_id, submitter_user_id, values_json)
                VALUES (?, ?, ?, ?, ?::jsonb)
                ON CONFLICT (tenant_id, task_id, submitter_user_id)
                DO UPDATE SET values_json = EXCLUDED.values_json, updated_at = CURRENT_TIMESTAMP
                """, UUID.randomUUID(), actor.tenantId(), taskId, actor.userId(), json(normalized));
        audit(actor, "GROUP_COLLECTION_SUBMITTED", taskId, requestId);
        return collectionTask(actor, groupId, taskId);
    }

    @Transactional
    public CollectionTask closeCollectionTask(AuthPrincipal actor, UUID groupId, UUID taskId, String confirmation,
            String requestId) {
        requireManager(actor, groupId);
        if (!"CLOSE_GROUP_COLLECTION".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "关闭资料收集需要显式确认");
        }
        int updated = jdbc.update("""
                UPDATE group_collection_tasks SET status = 'CLOSED', closed_by = ?, closed_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND group_id = ? AND id = ? AND status = 'OPEN'
                """, actor.userId(), actor.tenantId(), groupId, taskId);
        if (updated == 0) collectionTask(actor, groupId, taskId);
        audit(actor, "GROUP_COLLECTION_TASK_CLOSED", taskId, requestId);
        return collectionTask(actor, groupId, taskId);
    }

    public String exportCollectionTaskCsv(AuthPrincipal actor, UUID groupId, UUID taskId, String requestId) {
        requireManager(actor, groupId);
        CollectionTask task = collectionTask(actor, groupId, taskId);
        StringBuilder csv = new StringBuilder("\uFEFF提交人");
        task.fields().forEach(field -> csv.append(',').append(csvCell(field.label())));
        csv.append(",提交时间\r\n");
        task.submissions().forEach(submission -> {
            csv.append(csvCell(submission.submitterDisplayName()));
            task.fields().forEach(field -> csv.append(',').append(csvCell(
                    submission.values().getOrDefault(field.fieldKey(), ""))));
            csv.append(',').append(csvCell(submission.updatedAt().toString())).append("\r\n");
        });
        audit(actor, "GROUP_COLLECTION_EXPORTED", taskId, requestId);
        return csv.toString();
    }

    private CollectionTask collectionTask(AuthPrincipal actor, UUID groupId, UUID taskId) {
        GroupRole role = requireMember(actor, groupId);
        boolean canManage = role != GroupRole.MEMBER;
        List<CollectionField> fields = collectionFields(actor, taskId);
        List<CollectionSubmission> visible = collectionSubmissions(actor, taskId, canManage);
        CollectionSubmission mine = collectionSubmission(actor, taskId, actor.userId());
        return jdbc.query("""
                SELECT t.id, t.group_id, t.created_by, u.display_name, t.title, t.description, t.status,
                       t.due_at, t.closed_at,
                       (SELECT COUNT(*) FROM group_collection_submissions s WHERE s.tenant_id = t.tenant_id
                            AND s.task_id = t.id) submitted_count,
                       (SELECT COUNT(*) FROM group_members gm WHERE gm.tenant_id = t.tenant_id
                            AND gm.group_id = t.group_id) member_count
                FROM group_collection_tasks t JOIN identity_user_projection u
                  ON u.tenant_id = t.tenant_id AND u.id = t.created_by
                WHERE t.tenant_id = ? AND t.group_id = ? AND t.id = ?
                """, (rs, row) -> new CollectionTask(rs.getObject("id", UUID.class),
                        rs.getObject("group_id", UUID.class), rs.getObject("created_by", UUID.class),
                        rs.getString("display_name"), rs.getString("title"), rs.getString("description"),
                        effectiveCollectionStatus(rs.getString("status"), rs.getTimestamp("due_at").toInstant()),
                        rs.getTimestamp("due_at").toInstant(), instant(rs, "closed_at"),
                        rs.getInt("submitted_count"), rs.getInt("member_count"), canManage, mine, fields,
                        canManage ? visible : List.of()), actor.tenantId(), groupId, taskId).stream().findFirst()
                .orElseThrow(this::notFound);
    }

    private List<CollectionField> collectionFields(AuthPrincipal actor, UUID taskId) {
        return jdbc.query("""
                SELECT id, field_key, label, field_type, required, sort_order FROM group_collection_fields
                WHERE tenant_id = ? AND task_id = ? ORDER BY sort_order, id
                """, (rs, row) -> new CollectionField(rs.getObject("id", UUID.class), rs.getString("field_key"),
                        rs.getString("label"), rs.getString("field_type"), rs.getBoolean("required"),
                        rs.getInt("sort_order")), actor.tenantId(), taskId);
    }

    private List<CollectionSubmission> collectionSubmissions(AuthPrincipal actor, UUID taskId, boolean canManage) {
        String restriction = canManage ? "" : " AND s.submitter_user_id = ?";
        Object[] args = canManage ? new Object[]{actor.tenantId(), taskId}
                : new Object[]{actor.tenantId(), taskId, actor.userId()};
        return jdbc.query("""
                SELECT s.id, s.submitter_user_id, u.display_name, s.values_json::text, s.submitted_at, s.updated_at
                FROM group_collection_submissions s JOIN identity_user_projection u
                  ON u.tenant_id = s.tenant_id AND u.id = s.submitter_user_id
                WHERE s.tenant_id = ? AND s.task_id = ?
                """ + restriction + " ORDER BY s.updated_at, s.id", (rs, row) -> new CollectionSubmission(
                        rs.getObject("id", UUID.class), rs.getObject("submitter_user_id", UUID.class),
                        rs.getString("display_name"), readMap(rs.getString("values_json")),
                        rs.getTimestamp("submitted_at").toInstant(), rs.getTimestamp("updated_at").toInstant()), args);
    }

    private CollectionSubmission collectionSubmission(AuthPrincipal actor, UUID taskId, UUID userId) {
        return jdbc.query("""
                SELECT s.id, s.submitter_user_id, u.display_name, s.values_json::text, s.submitted_at, s.updated_at
                FROM group_collection_submissions s JOIN identity_user_projection u
                  ON u.tenant_id = s.tenant_id AND u.id = s.submitter_user_id
                WHERE s.tenant_id = ? AND s.task_id = ? AND s.submitter_user_id = ?
                """, (rs, row) -> new CollectionSubmission(rs.getObject("id", UUID.class),
                        rs.getObject("submitter_user_id", UUID.class), rs.getString("display_name"),
                        readMap(rs.getString("values_json")), rs.getTimestamp("submitted_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant()), actor.tenantId(), taskId, userId)
                .stream().findFirst().orElse(null);
    }

    private void validateCollectionValue(CollectionField field, String value) {
        try {
            if ("NUMBER".equals(field.fieldType())) new BigDecimal(value);
            if ("DATE".equals(field.fieldType())) java.time.LocalDate.parse(value);
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field.label() + "格式不正确");
        }
    }

    private String effectiveCollectionStatus(String status, Instant dueAt) {
        return "OPEN".equals(status) && !dueAt.isAfter(Instant.now()) ? "EXPIRED" : status;
    }

    private String json(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (JacksonException exception) { throw new IllegalStateException("无法保存资料收集数据", exception); }
    }

    private Map<String, String> readMap(String value) {
        try { return objectMapper.readValue(value, new TypeReference<Map<String, String>>() { }); }
        catch (JacksonException exception) { throw new IllegalStateException("资料收集数据损坏", exception); }
    }

    private java.sql.Array uuidArray(Set<UUID> values) {
        return jdbc.execute((ConnectionCallback<java.sql.Array>) connection ->
                connection.createArrayOf("uuid", values.toArray(UUID[]::new)));
    }

    private Announcement announcement(AuthPrincipal actor, UUID groupId, UUID announcementId) {
        return jdbc.query("""
                SELECT a.id, a.group_id, a.content, a.published_by, u.display_name published_by_display_name,
                       a.published_at,
                       (SELECT COUNT(*) FROM group_announcement_confirmations c
                        WHERE c.announcement_id = a.id) confirmed_count,
                       EXISTS(SELECT 1 FROM group_announcement_confirmations c
                              WHERE c.announcement_id = a.id AND c.user_id = ?) confirmed_by_me
                FROM group_announcements a
                JOIN identity_user_projection u ON u.tenant_id = a.tenant_id AND u.id = a.published_by
                WHERE a.tenant_id = ? AND a.group_id = ? AND a.id = ?
                """, (rs, row) -> new Announcement(rs.getObject("id", UUID.class),
                        rs.getObject("group_id", UUID.class), rs.getString("content"),
                        rs.getObject("published_by", UUID.class), rs.getString("published_by_display_name"),
                        rs.getTimestamp("published_at").toInstant(), rs.getInt("confirmed_count"),
                        rs.getBoolean("confirmed_by_me")), actor.userId(), actor.tenantId(), groupId, announcementId)
                .stream().findFirst().orElseThrow(this::notFound);
    }

    private GroupSummary summary(AuthPrincipal actor, UUID groupId) {
        return groups(actor).stream().filter(group -> group.id().equals(groupId)).findFirst()
                .orElseThrow(this::notFound);
    }

    private GroupSummary summary(ResultSet rs) throws SQLException {
        return new GroupSummary(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("description"),
                GroupRole.valueOf(rs.getString("role")), rs.getInt("member_count"), rs.getLong("last_sequence"),
                rs.getLong("last_read_sequence"),
                Math.max(0, rs.getLong("last_sequence") - rs.getLong("last_read_sequence")),
                rs.getString("latest_content"), rs.getTimestamp("latest_created_at") == null ? null
                        : rs.getTimestamp("latest_created_at").toInstant(), rs.getBoolean("mute_all"),
                MemberListVisibility.valueOf(rs.getString("member_list_visibility")), rs.getBoolean("pinned"),
                rs.getBoolean("muted"), rs.getString("draft"), GroupType.valueOf(rs.getString("group_type")),
                rs.getString("template_key"));
    }

    private GroupTemplate requireTemplate(UUID tenantId, String templateKey) {
        GroupTemplate template = findTemplate(tenantId, templateKey.trim());
        if (!template.active()) throw notFound();
        return template;
    }

    private GroupTemplate findTemplate(UUID tenantId, String templateKey) {
        return jdbc.query("""
                SELECT template_key, name, group_type, description, mute_all, member_list_visibility, active
                FROM group_templates WHERE tenant_id = ? AND template_key = ?
                """, (rs, row) -> template(rs), tenantId, templateKey).stream().findFirst().orElseThrow(this::notFound);
    }

    private GroupTemplate template(ResultSet rs) throws SQLException {
        return new GroupTemplate(rs.getString("template_key"), rs.getString("name"),
                GroupType.valueOf(rs.getString("group_type")), rs.getString("description"),
                rs.getBoolean("mute_all"), MemberListVisibility.valueOf(rs.getString("member_list_visibility")),
                rs.getBoolean("active"));
    }

    private GroupMessage message(ResultSet rs, UUID viewerUserId) throws SQLException {
        UUID senderUserId = rs.getObject("sender_user_id", UUID.class);
        UUID messageId = rs.getObject("id", UUID.class);
        boolean heardByMe = senderUserId.equals(viewerUserId) || !"VOICE".equals(rs.getString("message_type"))
                || voiceHeard(rs.getObject("tenant_id", UUID.class), messageId, viewerUserId);
        return new GroupMessage(rs.getObject("id", UUID.class), rs.getObject("group_id", UUID.class),
                senderUserId, rs.getString("sender_display_name"),
                rs.getObject("client_message_id", UUID.class), rs.getLong("sequence"),
                rs.getString("message_type"), rs.getObject("file_id", UUID.class), rs.getBoolean("mention_all"),
                (Integer) rs.getObject("voice_duration_seconds"), heardByMe,
                mentionedUserIds(rs.getObject("tenant_id", UUID.class), messageId),
                rs.getObject("reply_to_message_id", UUID.class),
                rs.getBoolean("important"), instant(rs, "edited_at"), instant(rs, "recalled_at"),
                rs.getTimestamp("recalled_at") == null ? rs.getString("content") : null,
                rs.getTimestamp("created_at").toInstant());
    }

    private Instant instant(ResultSet rs, String column) throws SQLException {
        java.sql.Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    @Override
    @Transactional(readOnly = true)
    public List<GroupMessage> messageContext(AuthPrincipal actor, UUID groupId, UUID messageId) {
        long anchor = requireMessage(actor, groupId, messageId).sequence();
        Long first = jdbc.queryForObject("""
                SELECT MIN(sequence) FROM (
                    SELECT m.sequence FROM group_messages m
                    JOIN identity_user_projection u ON u.id = m.sender_user_id AND u.tenant_id = m.tenant_id
                    WHERE m.tenant_id=? AND m.group_id=? AND m.sequence<=?
                    ORDER BY m.sequence DESC LIMIT 31
                ) preceding_messages
                """, Long.class, actor.tenantId(), groupId, anchor);
        if (first == null) throw notFound();
        List<GroupMessage> window = messages(actor, groupId, first - 1, 61);
        if (window.stream().noneMatch(message -> message.id().equals(messageId))) throw notFound();
        return window;
    }

    private GroupMessage requireMessage(AuthPrincipal actor, UUID groupId, UUID messageId) {
        requireMember(actor, groupId);
        return jdbc.query("""
                SELECT m.tenant_id, m.id, m.group_id, m.sender_user_id, u.display_name sender_display_name,
                       m.client_message_id, m.sequence, m.message_type, m.content, m.file_id,
                       m.voice_duration_seconds, m.mention_all, m.reply_to_message_id, m.important,
                       m.edited_at, m.recalled_at, m.created_at
                FROM group_messages m JOIN identity_user_projection u ON u.id = m.sender_user_id AND u.tenant_id = m.tenant_id
                WHERE m.tenant_id = ? AND m.group_id = ? AND m.id = ?
                """, (rs, row) -> message(rs, actor.userId()), actor.tenantId(), groupId, messageId).stream().findFirst()
                .orElseThrow(this::notFound);
    }

    private Map<String, Object> requireOwnedMessage(AuthPrincipal actor, UUID groupId, UUID messageId) {
        requireMember(actor, groupId);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT sender_user_id, message_type, content, created_at, recalled_at
                FROM group_messages WHERE tenant_id = ? AND group_id = ? AND id = ?
                """, actor.tenantId(), groupId, messageId);
        if (rows.isEmpty()) throw notFound();
        if (!actor.userId().equals(rows.getFirst().get("sender_user_id"))) {
            throw forbidden("只能操作自己发送的消息");
        }
        return rows.getFirst();
    }

    private MessagePolicy policy(AuthPrincipal actor) {
        MessagePolicyReader.Policy policy = messagePolicies.behaviorFor(actor.tenantId());
        return new MessagePolicy(policy.recallMinutes(), policy.editEnabled(), policy.editMinutes());
    }

    private List<GroupMessage> findMessage(AuthPrincipal actor, UUID groupId, UUID clientMessageId) {
        return jdbc.query("""
                SELECT m.tenant_id, m.id, m.group_id, m.sender_user_id, u.display_name sender_display_name,
                       m.client_message_id, m.sequence, m.message_type, m.content, m.file_id,
                       m.voice_duration_seconds, m.mention_all, m.reply_to_message_id, m.important,
                       m.edited_at, m.recalled_at, m.created_at
                FROM group_messages m JOIN identity_user_projection u ON u.id = m.sender_user_id AND u.tenant_id = m.tenant_id
                WHERE m.tenant_id = ? AND m.group_id = ? AND m.sender_user_id = ? AND m.client_message_id = ?
                """, (rs, row) -> message(rs, actor.userId()), actor.tenantId(), groupId, actor.userId(), clientMessageId);
    }

    private boolean voiceHeard(UUID tenantId, UUID messageId, UUID viewerUserId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM voice_message_heard_receipts
                WHERE tenant_id = ? AND conversation_type = 'GROUP' AND message_id = ? AND user_id = ?
                """, Integer.class, tenantId, messageId, viewerUserId);
        return count != null && count > 0;
    }

    private GroupMessage forViewer(GroupMessage message, UUID viewerUserId) {
        return new GroupMessage(message.id(), message.groupId(), message.senderUserId(), message.senderDisplayName(),
                message.clientMessageId(), message.sequence(), message.messageType(), message.fileId(),
                message.mentionAll(), message.voiceDurationSeconds(),
                !"VOICE".equals(message.messageType()) || message.senderUserId().equals(viewerUserId),
                message.mentionedUserIds(), message.replyToMessageId(), message.important(), message.editedAt(),
                message.recalledAt(), message.content(), message.createdAt());
    }

    private void requireVoiceDuration(int durationSeconds) {
        if (durationSeconds < 1 || durationSeconds > 60) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "语音时长必须为 1 至 60 秒");
        }
    }

    private void requireVoiceFile(SecureFileAccess.FileDescriptor file) {
        if (!Set.of("audio/mp4", "audio/aac").contains(file.mediaType())) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "语音消息仅支持 M4A 或 AAC 音频");
        }
        if (file.sizeBytes() <= 0 || file.sizeBytes() > 5L * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "语音文件不能超过 5 MB");
        }
    }

    private GroupRole requireMember(AuthPrincipal actor, UUID groupId) {
        List<String> roles = jdbc.queryForList("""
                SELECT gm.role FROM group_members gm
                JOIN group_chats g ON g.id = gm.group_id AND g.tenant_id = gm.tenant_id
                WHERE gm.tenant_id = ? AND gm.group_id = ? AND gm.user_id = ? AND g.status = 'ACTIVE'
                """, String.class, actor.tenantId(), groupId, actor.userId());
        if (roles.isEmpty()) {
            throw notFound();
        }
        return GroupRole.valueOf(roles.getFirst());
    }

    private GroupRole requireManager(AuthPrincipal actor, UUID groupId) {
        GroupRole role = requireMember(actor, groupId);
        if (role == GroupRole.MEMBER) {
            throw forbidden("需要群管理员权限");
        }
        return role;
    }

    private void requireOwner(AuthPrincipal actor, UUID groupId) {
        if (requireMember(actor, groupId) != GroupRole.OWNER) {
            throw forbidden("需要群主权限");
        }
    }

    private GroupRole memberRole(UUID tenantId, UUID groupId, UUID userId) {
        List<String> roles = jdbc.queryForList("""
                SELECT role FROM group_members WHERE tenant_id = ? AND group_id = ? AND user_id = ?
                """, String.class, tenantId, groupId, userId);
        return roles.isEmpty() ? null : GroupRole.valueOf(roles.getFirst());
    }

    private Member member(AuthPrincipal actor, UUID groupId, UUID userId) {
        return members(actor, groupId).stream().filter(value -> value.userId().equals(userId)).findFirst()
                .orElseThrow(this::notFound);
    }

    private void requireGroupMembers(AuthPrincipal actor, UUID groupId, Set<UUID> userIds) {
        for (UUID userId : userIds) {
            if (memberRole(actor.tenantId(), groupId, userId) == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "@提醒目标必须是当前群成员");
            }
        }
    }

    private List<UUID> mentionedUserIds(UUID tenantId, UUID messageId) {
        return jdbc.queryForList("SELECT mentioned_user_id FROM group_message_mentions "
                + "WHERE tenant_id = ? AND message_id = ?", UUID.class, tenantId, messageId);
    }

    private void publishGroupChanged(UUID tenantId, UUID groupId, String idempotencyKey) {
        List<UUID> memberIds = activeMemberIds(tenantId, groupId);
        publishMembershipChanged(tenantId, memberIds, groupId, idempotencyKey);
    }

    private void requireActiveUsers(UUID tenantId, Set<UUID> userIds) {
        if (userIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "至少选择一名成员");
        }
        for (UUID userId : userIds) {
            Integer count = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM identity_user_projection WHERE tenant_id = ? AND status = 'ACTIVE' AND id = ?
                    """, Integer.class, tenantId, userId);
            if (count == null || count == 0) {
                throw notFound();
            }
        }
    }

    private List<UUID> activeMemberIds(UUID tenantId, UUID groupId) {
        return jdbc.queryForList("""
                SELECT gm.user_id FROM group_members gm JOIN identity_user_projection u ON u.id = gm.user_id AND u.tenant_id = gm.tenant_id
                WHERE gm.tenant_id = ? AND gm.group_id = ? AND u.status = 'ACTIVE'
                """, UUID.class, tenantId, groupId);
    }

    private String notificationPreview(UUID tenantId, UUID groupId, UUID userId, String content) {
        Boolean muted = jdbc.query("""
                SELECT muted FROM conversation_preferences
                WHERE tenant_id = ? AND user_id = ? AND conversation_type = 'GROUP' AND conversation_id = ?
                """, (rs, row) -> rs.getBoolean("muted"), tenantId, userId, groupId).stream().findFirst()
                .orElse(false);
        return muted ? null : content;
    }

    private void publishMembershipChanged(UUID tenantId, List<UUID> memberIds, UUID groupId, String causationKey) {
        memberIds.forEach(userId -> realtimePublisher.publish(tenantId, userId, "group.membership.changed",
                Map.of("groupId", groupId), eventKey("group.membership.changed", groupId, causationKey, userId)));
    }

    private void audit(AuthPrincipal actor, String eventType, UUID targetId, String requestId) {
        auditLog.append(actor, eventType, "GROUP", targetId, requestId);
    }

    private String eventKey(Object... parts) {
        return String.join(":", java.util.Arrays.stream(parts).map(String::valueOf).toList());
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "群不存在");
    }

    private ResponseStatusException forbidden(String message) {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, message);
    }

    private record MessagePolicy(int recallMinutes, boolean editEnabled, int editMinutes) { }
}
