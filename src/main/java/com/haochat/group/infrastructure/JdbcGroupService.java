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
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JdbcGroupService extends GroupService implements GroupMessageCollaboration  {

    private final JdbcTemplate jdbc;
    private final RealtimePublisher realtimePublisher;
    private final NotificationPublisher notificationPublisher;
    private final SecureFileAccess fileAccess;
    private final AuditLogPort auditLog;
    private final MessagePolicyReader messagePolicies;

    public JdbcGroupService(JdbcTemplate jdbc, RealtimePublisher realtimePublisher,
            NotificationPublisher notificationPublisher, SecureFileAccess fileAccess, AuditLogPort auditLog,
            MessagePolicyReader messagePolicies) {
        this.jdbc = jdbc;
        this.realtimePublisher = realtimePublisher;
        this.notificationPublisher = notificationPublisher;
        this.fileAccess = fileAccess;
        this.auditLog = auditLog;
        this.messagePolicies = messagePolicies;
    }

    @Autowired
    public JdbcGroupService(GroupPersistence persistence, RealtimePublisher realtimePublisher,
            NotificationPublisher notificationPublisher, SecureFileAccess fileAccess, AuditLogPort auditLog,
            MessagePolicyReader messagePolicies) {
        this(persistence.jdbc(), realtimePublisher, notificationPublisher, fileAccess, auditLog, messagePolicies);
    }

    @Transactional
    public GroupSummary create(AuthPrincipal actor, String name, List<UUID> requestedMemberIds, String requestId) {
        LinkedHashSet<UUID> memberIds = new LinkedHashSet<>(requestedMemberIds);
        memberIds.add(actor.userId());
        requireActiveUsers(actor.tenantId(), memberIds);
        UUID groupId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO group_chats (id, tenant_id, name, created_by)
                VALUES (?, ?, ?, ?)
                """, groupId, actor.tenantId(), name.trim(), actor.userId());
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

    public List<GroupSummary> groups(AuthPrincipal actor) {
        return jdbc.query("""
                SELECT g.id, g.name, g.description, g.mute_all, g.member_list_visibility,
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
                SELECT m.id, m.group_id, m.sender_user_id, u.display_name sender_display_name,
                       m.client_message_id, m.sequence, m.message_type, m.content, m.file_id,
                       m.mention_all, m.reply_to_message_id, m.important, m.edited_at, m.recalled_at, m.created_at
                FROM group_messages m
                JOIN identity_user_projection u ON u.id = m.sender_user_id AND u.tenant_id = m.tenant_id
                WHERE m.tenant_id = ? AND m.group_id = ? AND m.sequence > ?
                ORDER BY m.sequence LIMIT ?
                """, (rs, row) -> message(rs), actor.tenantId(), groupId, Math.max(0, afterSequence), safeLimit);
    }

    @Transactional
    public GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
            String requestId) {
        return send(actor, groupId, clientMessageId, content, false, List.of(), null, false, requestId);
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
                SELECT m.id, m.group_id, m.sender_user_id, u.display_name sender_display_name,
                       m.client_message_id, m.sequence, m.message_type, m.content, m.file_id,
                       m.mention_all, m.reply_to_message_id, m.important, m.edited_at, m.recalled_at, m.created_at
                FROM group_messages m JOIN identity_user_projection u ON u.id = m.sender_user_id AND u.tenant_id = m.tenant_id
                WHERE m.id = ?
                """, (rs, row) -> message(rs), messageId);
        audit(actor, "GROUP_FILE_MESSAGE_SENT", messageId, requestId);
        memberIds.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId,
                "group.message.created", message, eventKey("group.message.created", messageId, userId)));
        return message;
    }

    @Transactional
    public GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
            boolean mentionAll, List<UUID> requestedMentionUserIds, String requestId) {
        return send(actor, groupId, clientMessageId, content, mentionAll, requestedMentionUserIds, null, false,
                requestId);
    }

    @Transactional
    public GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
            boolean mentionAll, List<UUID> requestedMentionUserIds, UUID replyToMessageId, boolean important,
            String requestId) {
        GroupRole role = requireMember(actor, groupId);
        requireCanSend(actor, groupId, role);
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
                SELECT m.id, m.group_id, m.sender_user_id, u.display_name sender_display_name,
                       m.client_message_id, m.sequence, m.message_type, m.content, m.file_id,
                       m.mention_all, m.reply_to_message_id, m.important, m.edited_at, m.recalled_at, m.created_at
                FROM group_messages m JOIN identity_user_projection u ON u.id = m.sender_user_id AND u.tenant_id = m.tenant_id
                WHERE m.id = ?
                """, (rs, row) -> message(rs), messageId);
        audit(actor, "GROUP_MESSAGE_SENT", messageId, requestId);
        List<UUID> memberIds = activeMemberIds(actor.tenantId(), groupId);
        memberIds.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId,
                "group.message.created", message, eventKey("group.message.created", messageId, userId)));
        LinkedHashSet<UUID> notificationUsers = new LinkedHashSet<>(mentionUserIds);
        if (mentionAll) notificationUsers.addAll(memberIds);
        notificationUsers.remove(actor.userId());
        notificationUsers.forEach(userId -> notificationPublisher.publish(actor.tenantId(), userId,
                mentionAll ? "GROUP_MENTION_ALL" : "GROUP_MENTION", actor.userId(), "MESSAGE", messageId,
                notificationPreview(actor.tenantId(), groupId, userId, content.trim())));
        return message;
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
        jdbc.update("UPDATE group_messages SET content = ?, edited_at = CURRENT_TIMESTAMP WHERE id = ?",
                content.trim(), messageId);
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
        jdbc.update("UPDATE group_messages SET recalled_at = COALESCE(recalled_at, CURRENT_TIMESTAMP) WHERE id = ?",
                messageId);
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
        boolean canSeeDetails = role != GroupRole.MEMBER;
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

    public List<GroupSearchHit> searchMessages(AuthPrincipal actor, String query, int limit) {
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
                  AND m.message_type = 'TEXT' AND m.recalled_at IS NULL AND m.content ILIKE ?
                ORDER BY m.created_at DESC LIMIT ?
                """, (rs, row) -> new GroupSearchHit(rs.getObject("id", UUID.class),
                        rs.getObject("group_id", UUID.class), rs.getObject("sender_user_id", UUID.class),
                        rs.getString("content"), rs.getTimestamp("created_at").toInstant()), actor.tenantId(),
                actor.userId(), "%" + keyword.replace("%", "\\%").replace("_", "\\_") + "%",
                Math.max(1, Math.min(limit, 100)));
    }

    public List<GroupFavorite> favorites(AuthPrincipal actor, int limit) {
        return jdbc.query("""
                SELECT m.id message_id, m.group_id, m.sender_user_id, m.message_type, m.file_id,
                       m.recalled_at, m.content, f.created_at
                FROM message_favorites f JOIN group_messages m
                  ON m.tenant_id = f.tenant_id AND m.id = f.message_id
                JOIN group_members gm ON gm.tenant_id = m.tenant_id AND gm.group_id = m.group_id
                  AND gm.user_id = f.user_id
                JOIN group_chats g ON g.tenant_id = m.tenant_id AND g.id = m.group_id AND g.status = 'ACTIVE'
                WHERE f.tenant_id = ? AND f.user_id = ? AND f.conversation_type = 'GROUP'
                ORDER BY f.created_at DESC LIMIT ?
                """, (rs, row) -> new GroupFavorite(rs.getObject("message_id", UUID.class),
                        rs.getObject("group_id", UUID.class), rs.getObject("sender_user_id", UUID.class),
                        rs.getString("message_type"), rs.getObject("file_id", UUID.class),
                        rs.getTimestamp("recalled_at") == null ? rs.getString("content") : null,
                        rs.getTimestamp("recalled_at") != null, rs.getTimestamp("created_at").toInstant()),
                actor.tenantId(), actor.userId(), Math.max(1, Math.min(limit, 200)));
    }

    @Override
    @Transactional
    public int redactExpired(UUID tenantId, Instant cutoff) {
        return jdbc.update("""
                UPDATE group_messages SET content = '[已按企业留存策略清理]', recalled_at = CURRENT_TIMESTAMP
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
        return send(actor, groupId, clientMessageId, safeContent, false, List.of(), null, false, requestId).id();
    }

    private String safeForwardContent(String type, String content) {
        return "TEXT".equals(type) ? content : "[文件消息，需在原会话按权限访问]";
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
                rs.getBoolean("muted"), rs.getString("draft"));
    }

    private GroupMessage message(ResultSet rs) throws SQLException {
        return new GroupMessage(rs.getObject("id", UUID.class), rs.getObject("group_id", UUID.class),
                rs.getObject("sender_user_id", UUID.class), rs.getString("sender_display_name"),
                rs.getObject("client_message_id", UUID.class), rs.getLong("sequence"),
                rs.getString("message_type"), rs.getObject("file_id", UUID.class), rs.getBoolean("mention_all"),
                mentionedUserIds(rs.getObject("id", UUID.class)), rs.getObject("reply_to_message_id", UUID.class),
                rs.getBoolean("important"), instant(rs, "edited_at"), instant(rs, "recalled_at"),
                rs.getTimestamp("recalled_at") == null ? rs.getString("content") : null,
                rs.getTimestamp("created_at").toInstant());
    }

    private Instant instant(ResultSet rs, String column) throws SQLException {
        java.sql.Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private GroupMessage requireMessage(AuthPrincipal actor, UUID groupId, UUID messageId) {
        requireMember(actor, groupId);
        return jdbc.query("""
                SELECT m.id, m.group_id, m.sender_user_id, u.display_name sender_display_name,
                       m.client_message_id, m.sequence, m.message_type, m.content, m.file_id,
                       m.mention_all, m.reply_to_message_id, m.important, m.edited_at, m.recalled_at, m.created_at
                FROM group_messages m JOIN identity_user_projection u ON u.id = m.sender_user_id AND u.tenant_id = m.tenant_id
                WHERE m.tenant_id = ? AND m.group_id = ? AND m.id = ?
                """, (rs, row) -> message(rs), actor.tenantId(), groupId, messageId).stream().findFirst()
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
                SELECT m.id, m.group_id, m.sender_user_id, u.display_name sender_display_name,
                       m.client_message_id, m.sequence, m.message_type, m.content, m.file_id,
                       m.mention_all, m.reply_to_message_id, m.important, m.edited_at, m.recalled_at, m.created_at
                FROM group_messages m JOIN identity_user_projection u ON u.id = m.sender_user_id AND u.tenant_id = m.tenant_id
                WHERE m.tenant_id = ? AND m.group_id = ? AND m.sender_user_id = ? AND m.client_message_id = ?
                """, (rs, row) -> message(rs), actor.tenantId(), groupId, actor.userId(), clientMessageId);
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

    private List<UUID> mentionedUserIds(UUID messageId) {
        return jdbc.queryForList("SELECT mentioned_user_id FROM group_message_mentions WHERE message_id = ?",
                UUID.class, messageId);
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
