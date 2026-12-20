package com.haochat.messaging.infrastructure;



import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import com.haochat.messaging.DirectMessagingService;
import com.haochat.messaging.api.RealtimePublisher;
import com.haochat.collaboration.MessagePolicyReader;
import com.haochat.shared.audit.AuditLogPort;
import com.haochat.file.api.SecureFileAccess;
import com.haochat.messaging.api.DirectMessageCollaboration;
import com.haochat.messaging.api.DirectMessageCollaboration.MessageSnapshot;
import com.haochat.identity.AuthPrincipal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JdbcDirectMessagingService extends DirectMessagingService implements DirectMessageCollaboration  {

    private final JdbcTemplate jdbc;
    private final RealtimePublisher realtimePublisher;
    private final SecureFileAccess fileAccess;
    private final AuditLogPort auditLog;
    private final MessagePolicyReader messagePolicies;

    public JdbcDirectMessagingService(JdbcTemplate jdbc, RealtimePublisher realtimePublisher,
            SecureFileAccess fileAccess, AuditLogPort auditLog, MessagePolicyReader messagePolicies) {
        this.jdbc = jdbc;
        this.realtimePublisher = realtimePublisher;
        this.fileAccess = fileAccess;
        this.auditLog = auditLog;
        this.messagePolicies = messagePolicies;
    }

    @Autowired
    public JdbcDirectMessagingService(MessagingPersistence persistence,
            RealtimePublisher realtimePublisher, SecureFileAccess fileAccess, AuditLogPort auditLog,
            MessagePolicyReader messagePolicies) {
        this(persistence.jdbc(), realtimePublisher, fileAccess, auditLog, messagePolicies);
    }

    @Transactional
    public Conversation open(AuthPrincipal actor, UUID peerUserId, String requestId) {
        if (actor.userId().equals(peerUserId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不能与自己创建单聊");
        }
        requireActiveUser(actor.tenantId(), peerUserId);
        requireContactAllowed(actor.tenantId(), actor.userId(), peerUserId);
        UUID low = actor.userId().compareTo(peerUserId) < 0 ? actor.userId() : peerUserId;
        UUID high = actor.userId().compareTo(peerUserId) < 0 ? peerUserId : actor.userId();
        UUID proposedConversationId = UUID.randomUUID();
        int created = jdbc.update("""
                INSERT INTO direct_conversations (id, tenant_id, participant_low_id, participant_high_id)
                VALUES (?, ?, ?, ?) ON CONFLICT (tenant_id, participant_low_id, participant_high_id) DO NOTHING
                """, proposedConversationId, actor.tenantId(), low, high);
        UUID conversationId = jdbc.queryForObject("""
                SELECT id FROM direct_conversations
                WHERE tenant_id = ? AND participant_low_id = ? AND participant_high_id = ?
                """, UUID.class, actor.tenantId(), low, high);
        jdbc.update("""
                INSERT INTO direct_conversation_members (tenant_id, conversation_id, user_id)
                VALUES (?, ?, ?), (?, ?, ?) ON CONFLICT DO NOTHING
                """, actor.tenantId(), conversationId, low, actor.tenantId(), conversationId, high);
        if (created == 1) {
            audit(actor, "DIRECT_CONVERSATION_OPENED", conversationId, requestId);
        }
        return conversation(actor, conversationId);
    }

    public List<Conversation> conversations(AuthPrincipal actor) {
        return jdbc.query("""
                SELECT c.id, c.last_sequence, m.last_read_sequence,
                       peer.id peer_user_id, peer.display_name peer_display_name,
                       peer.member_type peer_member_type, peer.external_organization peer_external_organization,
                       EXISTS(SELECT 1 FROM contact_preferences cp
                           WHERE cp.tenant_id = c.tenant_id AND cp.blocked = TRUE
                             AND ((cp.owner_user_id = m.user_id AND cp.contact_user_id = peer.id)
                               OR (cp.owner_user_id = peer.id AND cp.contact_user_id = m.user_id))) peer_blocked,
                       latest.content latest_content, latest.message_type latest_message_type,
                       latest.created_at latest_created_at,
                       COALESCE(pref.pinned, FALSE) pinned, COALESCE(pref.muted, FALSE) muted,
                       COALESCE(pref.draft, '') draft
                FROM direct_conversation_members m
                JOIN direct_conversations c ON c.id = m.conversation_id AND c.tenant_id = m.tenant_id
                JOIN identity_user_projection peer ON peer.tenant_id = c.tenant_id
                    AND peer.id = CASE WHEN c.participant_low_id = m.user_id
                                      THEN c.participant_high_id ELSE c.participant_low_id END
                LEFT JOIN LATERAL (
                    SELECT CASE message_type WHEN 'TEXT' THEN content WHEN 'VOICE' THEN '[语音]'
                               ELSE '[文件]' END content, message_type, created_at FROM direct_messages
                    WHERE conversation_id = c.id ORDER BY sequence DESC LIMIT 1
                ) latest ON TRUE
                LEFT JOIN conversation_preferences pref ON pref.tenant_id = m.tenant_id
                    AND pref.user_id = m.user_id AND pref.conversation_type = 'DIRECT'
                    AND pref.conversation_id = c.id
                WHERE m.tenant_id = ? AND m.user_id = ?
                ORDER BY COALESCE(pref.pinned, FALSE) DESC,
                         COALESCE(latest.created_at, c.created_at) DESC, c.id
                """, (rs, row) -> new Conversation(rs.getObject("id", UUID.class),
                        rs.getObject("peer_user_id", UUID.class), rs.getString("peer_display_name"),
                        rs.getLong("last_sequence"), rs.getLong("last_read_sequence"),
                        Math.max(0, rs.getLong("last_sequence") - rs.getLong("last_read_sequence")),
                        rs.getString("latest_content"),
                        rs.getTimestamp("latest_created_at") == null ? null
                                : rs.getTimestamp("latest_created_at").toInstant(),
                        rs.getBoolean("pinned"), rs.getBoolean("muted"), rs.getString("draft"),
                        rs.getString("peer_member_type"), rs.getString("peer_external_organization"),
                        rs.getBoolean("peer_blocked")),
                actor.tenantId(), actor.userId());
    }

    @Transactional
    public Conversation updatePreference(AuthPrincipal actor, UUID conversationId, boolean pinned, boolean muted,
            String draft, String requestId) {
        requireMember(actor, conversationId);
        jdbc.update("""
                INSERT INTO conversation_preferences
                    (tenant_id, user_id, conversation_type, conversation_id, pinned, muted, draft, updated_at)
                VALUES (?, ?, 'DIRECT', ?, ?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (tenant_id, user_id, conversation_type, conversation_id)
                DO UPDATE SET pinned = EXCLUDED.pinned, muted = EXCLUDED.muted, draft = EXCLUDED.draft,
                              updated_at = CURRENT_TIMESTAMP
                """, actor.tenantId(), actor.userId(), conversationId, pinned, muted, draft);
        audit(actor, "DIRECT_CONVERSATION_PREFERENCE_CHANGED", conversationId, requestId);
        return conversation(actor, conversationId);
    }

    public List<Message> messages(AuthPrincipal actor, UUID conversationId, long afterSequence, int limit) {
        requireMember(actor, conversationId);
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return jdbc.query("""
                SELECT id, tenant_id, conversation_id, sender_user_id, client_message_id, sequence, message_type,
                       content, file_id, voice_duration_seconds, reply_to_message_id, important, edited_at,
                       recalled_at, created_at
                FROM direct_messages
                WHERE tenant_id = ? AND conversation_id = ? AND sequence > ?
                ORDER BY sequence LIMIT ?
                """, (rs, row) -> message(rs, actor.userId()), actor.tenantId(), conversationId,
                Math.max(0, afterSequence), safeLimit);
    }

    @Transactional
    public Message send(AuthPrincipal actor, UUID conversationId, UUID clientMessageId, String content,
            String requestId) {
        return send(actor, conversationId, clientMessageId, content, null, false, null, requestId);
    }

    @Transactional
    public Message send(AuthPrincipal actor, UUID conversationId, UUID clientMessageId, String content,
            UUID replyToMessageId, boolean important, String deliveryReason, String requestId) {
        requireMember(actor, conversationId);
        if (important) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "受控重要通知只能由授权管理员在企业群内发起");
        }
        if (replyToMessageId != null) requireMessage(actor, conversationId, replyToMessageId);
        List<Message> existing = findByClientMessageId(actor, conversationId, clientMessageId);
        if (!existing.isEmpty()) {
            return existing.getFirst();
        }
        Map<String, Object> conversation = jdbc.queryForMap("""
                SELECT last_sequence, participant_low_id, participant_high_id
                FROM direct_conversations WHERE id = ? AND tenant_id = ? FOR UPDATE
                """, conversationId, actor.tenantId());
        UUID low = (UUID) conversation.get("participant_low_id");
        UUID high = (UUID) conversation.get("participant_high_id");
        UUID peerUserId = actor.userId().equals(low) ? high : low;
        requireActiveUser(actor.tenantId(), peerUserId);
        requireContactAllowed(actor.tenantId(), actor.userId(), peerUserId);
        existing = findByClientMessageId(actor, conversationId, clientMessageId);
        if (!existing.isEmpty()) {
            return existing.getFirst();
        }
        long sequence = ((Number) conversation.get("last_sequence")).longValue() + 1;
        UUID messageId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO direct_messages
                    (id, tenant_id, conversation_id, sender_user_id, client_message_id, sequence,
                     message_type, content, reply_to_message_id, important)
                VALUES (?, ?, ?, ?, ?, ?, 'TEXT', ?, ?, ?)
                """, messageId, actor.tenantId(), conversationId, actor.userId(), clientMessageId, sequence,
                content.trim(), replyToMessageId, important);
        jdbc.update("UPDATE direct_conversations SET last_sequence = ?, updated_at = CURRENT_TIMESTAMP "
                + "WHERE id = ? AND tenant_id = ?", sequence, conversationId, actor.tenantId());
        jdbc.update("UPDATE direct_conversation_members SET last_read_sequence = ? "
                + "WHERE tenant_id = ? AND conversation_id = ? AND user_id = ?", sequence, actor.tenantId(), conversationId,
                actor.userId());
        Message message = jdbc.queryForObject("""
                SELECT id, tenant_id, conversation_id, sender_user_id, client_message_id, sequence, message_type,
                       content, file_id, voice_duration_seconds, reply_to_message_id, important, edited_at,
                       recalled_at, created_at
                FROM direct_messages WHERE id = ? AND tenant_id = ? AND conversation_id = ?
                """, (rs, row) -> message(rs, actor.userId()), messageId, actor.tenantId(), conversationId);
        audit(actor, "DIRECT_MESSAGE_SENT", messageId, requestId);
        realtimePublisher.publish(actor.tenantId(), low, "message.created", forViewer(message, low),
                eventKey("message.created", messageId, low));
        realtimePublisher.publish(actor.tenantId(), high, "message.created", forViewer(message, high),
                eventKey("message.created", messageId, high));
        return message;
    }

    @Transactional
    public Message edit(AuthPrincipal actor, UUID conversationId, UUID messageId, String content, String requestId) {
        Map<String, Object> current = requireOwnedMessage(actor, conversationId, messageId);
        MessagePolicy policy = policy(actor);
        if (!policy.editEnabled()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "企业已关闭消息编辑");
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
                VALUES (?, ?, 'DIRECT', ?, ?, ?, ?)
                """, UUID.randomUUID(), actor.tenantId(), conversationId, messageId, actor.userId(),
                current.get("content"));
        jdbc.update("UPDATE direct_messages SET content = ?, edited_at = CURRENT_TIMESTAMP "
                + "WHERE id = ? AND tenant_id = ? AND conversation_id = ?", content.trim(), messageId,
                actor.tenantId(), conversationId);
        audit(actor, "DIRECT_MESSAGE_EDITED", messageId, requestId);
        Message edited = requireMessage(actor, conversationId, messageId);
        List<UUID> participants = directParticipantIds(actor, conversationId);
        participants.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId,
                "message.updated", forViewer(edited, userId),
                eventKey("message.updated", edited.editedAt(), messageId, userId)));
        return edited;
    }

    @Transactional
    public Message recall(AuthPrincipal actor, UUID conversationId, UUID messageId, String requestId) {
        Map<String, Object> current = requireOwnedMessage(actor, conversationId, messageId);
        MessagePolicy policy = policy(actor);
        Instant createdAt = ((java.sql.Timestamp) current.get("created_at")).toInstant();
        if (createdAt.plusSeconds(policy.recallMinutes() * 60L).isBefore(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "消息已超过撤回时限");
        }
        jdbc.update("UPDATE direct_messages SET recalled_at = COALESCE(recalled_at, CURRENT_TIMESTAMP) "
                + "WHERE id = ? AND tenant_id = ? AND conversation_id = ?", messageId, actor.tenantId(),
                conversationId);
        audit(actor, "DIRECT_MESSAGE_RECALLED", messageId, requestId);
        Message recalled = requireMessage(actor, conversationId, messageId);
        List<UUID> participants = directParticipantIds(actor, conversationId);
        participants.forEach(userId -> realtimePublisher.publish(actor.tenantId(), userId,
                "message.recalled", recalled, eventKey("message.recalled", messageId, userId)));
        return recalled;
    }

    @Transactional
    public void favorite(AuthPrincipal actor, UUID conversationId, UUID messageId, String requestId) {
        requireMessage(actor, conversationId, messageId);
        jdbc.update("""
                INSERT INTO message_favorites (tenant_id, user_id, conversation_type, conversation_id, message_id)
                VALUES (?, ?, 'DIRECT', ?, ?) ON CONFLICT DO NOTHING
                """, actor.tenantId(), actor.userId(), conversationId, messageId);
        audit(actor, "DIRECT_MESSAGE_FAVORITED", messageId, requestId);
    }

    @Transactional
    public void unfavorite(AuthPrincipal actor, UUID conversationId, UUID messageId, String requestId) {
        requireMember(actor, conversationId);
        jdbc.update("DELETE FROM message_favorites WHERE tenant_id = ? AND user_id = ? "
                + "AND conversation_type = 'DIRECT' AND conversation_id = ? AND message_id = ?",
                actor.tenantId(), actor.userId(), conversationId, messageId);
        audit(actor, "DIRECT_MESSAGE_UNFAVORITED", messageId, requestId);
    }

    @Transactional
    public Confirmation confirmImportant(AuthPrincipal actor, UUID conversationId, UUID messageId,
            String requestId) {
        Message message = requireMessage(actor, conversationId, messageId);
        if (!message.important()) throw new ResponseStatusException(HttpStatus.CONFLICT, "消息未标记为重要");
        if (actor.userId().equals(message.senderUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "发送者无需确认自己发送的重要消息");
        }
        jdbc.update("""
                INSERT INTO important_message_confirmations
                    (tenant_id, conversation_type, conversation_id, message_id, user_id)
                VALUES (?, 'DIRECT', ?, ?, ?) ON CONFLICT DO NOTHING
                """, actor.tenantId(), conversationId, messageId, actor.userId());
        audit(actor, "DIRECT_IMPORTANT_MESSAGE_CONFIRMED", messageId, requestId);
        return importantConfirmation(actor, conversationId, messageId);
    }

    public Confirmation importantConfirmation(AuthPrincipal actor, UUID conversationId, UUID messageId) {
        Message message = requireMessage(actor, conversationId, messageId);
        if (!message.important()) throw new ResponseStatusException(HttpStatus.CONFLICT, "消息未标记为重要");
        if (!actor.userId().equals(message.senderUserId())) {
            Integer mine = jdbc.queryForObject("SELECT COUNT(*) FROM important_message_confirmations WHERE "
                    + "tenant_id = ? AND conversation_type = 'DIRECT' AND message_id = ? AND user_id = ?",
                    Integer.class, actor.tenantId(), messageId, actor.userId());
            return new Confirmation(messageId, mine != null && mine > 0 ? 1 : 0, 1,
                    mine != null && mine > 0, List.of());
        }
        List<UUID> confirmed = jdbc.queryForList("SELECT user_id FROM important_message_confirmations WHERE "
                + "tenant_id = ? AND conversation_type = 'DIRECT' AND message_id = ?", UUID.class,
                actor.tenantId(), messageId);
        UUID peer = jdbc.queryForObject("SELECT CASE WHEN participant_low_id = ? THEN participant_high_id "
                + "ELSE participant_low_id END FROM direct_conversations WHERE tenant_id = ? AND id = ?",
                UUID.class, actor.userId(), actor.tenantId(), conversationId);
        boolean peerConfirmed = confirmed.contains(peer);
        List<UUID> pending = peerConfirmed ? List.of() : List.of(peer);
        return new Confirmation(messageId, peerConfirmed ? 1 : 0, 1, false, pending);
    }

    @Override
    public List<Favorite> favorites(AuthPrincipal actor, int limit, UUID conversationId) {
        if (conversationId != null) requireMember(actor, conversationId);
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return jdbc.query("""
                SELECT m.id message_id, m.conversation_id, m.sender_user_id, m.message_type, m.file_id,
                       m.recalled_at, m.content, f.created_at
                FROM message_favorites f
                JOIN direct_messages m ON m.tenant_id = f.tenant_id AND m.id = f.message_id
                JOIN direct_conversation_members cm ON cm.tenant_id = m.tenant_id
                    AND cm.conversation_id = m.conversation_id AND cm.user_id = f.user_id
                WHERE f.tenant_id = ? AND f.user_id = ? AND f.conversation_type = 'DIRECT'
                  AND m.conversation_id = COALESCE(CAST(? AS uuid), m.conversation_id)
                ORDER BY f.created_at DESC, m.id DESC LIMIT ?
                """, (rs, row) -> new Favorite(rs.getObject("message_id", UUID.class),
                        rs.getObject("conversation_id", UUID.class), rs.getObject("sender_user_id", UUID.class),
                        rs.getString("message_type"), rs.getObject("file_id", UUID.class),
                        rs.getTimestamp("recalled_at") == null ? rs.getString("content") : null,
                        rs.getTimestamp("recalled_at") != null, rs.getTimestamp("created_at").toInstant()),
                actor.tenantId(), actor.userId(), conversationId, safeLimit);
    }

    @Override
    public List<SearchHit> search(AuthPrincipal actor, String query, int limit, UUID conversationId) {
        if (conversationId != null) requireMember(actor, conversationId);
        String keyword = query.trim();
        if (keyword.length() < 2 || keyword.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "搜索关键词长度应为 2 至 100 个字符");
        }
        return jdbc.query("""
                SELECT m.id, m.conversation_id, m.sender_user_id, m.content, m.created_at
                FROM direct_messages m JOIN direct_conversation_members cm
                  ON cm.tenant_id = m.tenant_id AND cm.conversation_id = m.conversation_id
                WHERE m.tenant_id = ? AND cm.user_id = ? AND m.message_type = 'TEXT'
                  AND m.conversation_id = COALESCE(CAST(? AS uuid), m.conversation_id)
                  AND m.recalled_at IS NULL AND m.content ILIKE ?
                ORDER BY m.created_at DESC, m.id DESC LIMIT ?
                """, (rs, row) -> new SearchHit(rs.getObject("id", UUID.class),
                        rs.getObject("conversation_id", UUID.class), rs.getObject("sender_user_id", UUID.class),
                        rs.getString("content"), rs.getTimestamp("created_at").toInstant()), actor.tenantId(),
                actor.userId(), conversationId, "%" + keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%",
                Math.max(1, Math.min(limit, 100)));
    }

    @Override
    @Transactional
    public int redactExpired(UUID tenantId, Instant cutoff) {
        return jdbc.update("""
                UPDATE direct_messages
                SET content = CASE WHEN message_type = 'TEXT' THEN '[已按企业留存策略清理]' ELSE NULL END,
                    recalled_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND created_at < ? AND recalled_at IS NULL AND important = FALSE
                  AND NOT EXISTS (SELECT 1 FROM important_message_confirmations c
                    WHERE c.tenant_id = direct_messages.tenant_id AND c.conversation_type = 'DIRECT'
                      AND c.message_id = direct_messages.id)
                """, tenantId, java.sql.Timestamp.from(cutoff));
    }

    @Override
    public List<MessageSnapshot> snapshots(AuthPrincipal actor, UUID conversationId, List<UUID> messageIds) {
        requireMember(actor, conversationId);
        if (messageIds.isEmpty() || messageIds.size() > 50 || messageIds.stream().distinct().count() != messageIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "转发消息数量应为 1 至 50 且不能重复");
        }
        List<MessageSnapshot> result = new java.util.ArrayList<>();
        for (UUID id : messageIds) {
            result.add(jdbc.query("""
                    SELECT m.id, m.sender_user_id, u.display_name, m.message_type, m.content, m.recalled_at,
                           m.created_at FROM direct_messages m JOIN identity_user_projection u
                      ON u.tenant_id = m.tenant_id AND u.id = m.sender_user_id
                    WHERE m.tenant_id = ? AND m.conversation_id = ? AND m.id = ?
                    """, (rs, row) -> new MessageSnapshot(rs.getObject("id", UUID.class),
                            rs.getObject("sender_user_id", UUID.class), rs.getString("display_name"),
                            rs.getString("message_type"), rs.getTimestamp("recalled_at") == null
                                    ? safeForwardContent(rs.getString("message_type"), rs.getString("content"))
                                    : "[已撤回消息]", rs.getTimestamp("created_at").toInstant()),
                    actor.tenantId(), conversationId, id).stream().findFirst()
                    .orElseThrow(() -> notFound("消息不存在")));
        }
        return result;
    }

    @Override
    @Transactional
    public UUID sendForwarded(AuthPrincipal actor, UUID conversationId, UUID clientMessageId, String safeContent,
            String requestId) {
        return send(actor, conversationId, clientMessageId, safeContent, null, false, null, requestId).id();
    }

    private String safeForwardContent(String type, String content) {
        return switch (type) {
            case "TEXT" -> content;
            case "VOICE" -> "[语音消息，需在原会话按权限播放]";
            default -> "[文件消息，需在原会话按权限访问]";
        };
    }

    @Transactional
    public Message sendFile(AuthPrincipal actor, UUID conversationId, UUID clientMessageId, UUID fileId,
            String requestId) {
        requireMember(actor, conversationId);
        List<Message> existing = findByClientMessageId(actor, conversationId, clientMessageId);
        if (!existing.isEmpty()) {
            return existing.getFirst();
        }
        Map<String, Object> conversation = jdbc.queryForMap("""
                SELECT last_sequence, participant_low_id, participant_high_id
                FROM direct_conversations WHERE id = ? AND tenant_id = ? FOR UPDATE
                """, conversationId, actor.tenantId());
        existing = findByClientMessageId(actor, conversationId, clientMessageId);
        if (!existing.isEmpty()) {
            return existing.getFirst();
        }
        UUID low = (UUID) conversation.get("participant_low_id");
        UUID high = (UUID) conversation.get("participant_high_id");
        UUID peerUserId = actor.userId().equals(low) ? high : low;
        requireActiveUser(actor.tenantId(), peerUserId);
        requireContactAllowed(actor.tenantId(), actor.userId(), peerUserId);
        fileAccess.require(actor, fileId, SecureFileAccess.Permission.FORWARD);
        fileAccess.grantFromConversation(actor, fileId, "DIRECT", conversationId, List.of(low, high), requestId);
        long sequence = ((Number) conversation.get("last_sequence")).longValue() + 1;
        UUID messageId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO direct_messages
                    (id, tenant_id, conversation_id, sender_user_id, client_message_id, sequence,
                     message_type, content, file_id)
                VALUES (?, ?, ?, ?, ?, ?, 'FILE', NULL, ?)
                """, messageId, actor.tenantId(), conversationId, actor.userId(), clientMessageId, sequence, fileId);
        jdbc.update("UPDATE direct_conversations SET last_sequence = ?, updated_at = CURRENT_TIMESTAMP "
                + "WHERE id = ? AND tenant_id = ?", sequence, conversationId, actor.tenantId());
        jdbc.update("UPDATE direct_conversation_members SET last_read_sequence = ? "
                + "WHERE tenant_id = ? AND conversation_id = ? AND user_id = ?", sequence, actor.tenantId(), conversationId,
                actor.userId());
        Message message = jdbc.queryForObject("""
                SELECT id, tenant_id, conversation_id, sender_user_id, client_message_id, sequence, message_type,
                       content, file_id, voice_duration_seconds, reply_to_message_id, important, edited_at,
                       recalled_at, created_at
                FROM direct_messages WHERE id = ? AND tenant_id = ? AND conversation_id = ?
                """, (rs, row) -> message(rs, actor.userId()), messageId, actor.tenantId(), conversationId);
        audit(actor, "DIRECT_FILE_MESSAGE_SENT", messageId, requestId);
        realtimePublisher.publish(actor.tenantId(), low, "message.created", forViewer(message, low),
                eventKey("message.created", messageId, low));
        realtimePublisher.publish(actor.tenantId(), high, "message.created", forViewer(message, high),
                eventKey("message.created", messageId, high));
        return message;
    }

    @Transactional
    public Message sendVoice(AuthPrincipal actor, UUID conversationId, UUID clientMessageId, UUID fileId,
            int durationSeconds, String requestId) {
        requireVoiceDuration(durationSeconds);
        requireMember(actor, conversationId);
        List<Message> existing = findByClientMessageId(actor, conversationId, clientMessageId);
        if (!existing.isEmpty()) return existing.getFirst();
        Map<String, Object> conversation = jdbc.queryForMap("""
                SELECT last_sequence, participant_low_id, participant_high_id
                FROM direct_conversations WHERE id = ? AND tenant_id = ? FOR UPDATE
                """, conversationId, actor.tenantId());
        existing = findByClientMessageId(actor, conversationId, clientMessageId);
        if (!existing.isEmpty()) return existing.getFirst();
        UUID low = (UUID) conversation.get("participant_low_id");
        UUID high = (UUID) conversation.get("participant_high_id");
        UUID peerUserId = actor.userId().equals(low) ? high : low;
        requireActiveUser(actor.tenantId(), peerUserId);
        requireContactAllowed(actor.tenantId(), actor.userId(), peerUserId);
        SecureFileAccess.FileDescriptor file = fileAccess.require(actor, fileId, SecureFileAccess.Permission.FORWARD);
        requireVoiceFile(file);
        fileAccess.grantFromConversation(actor, fileId, "DIRECT", conversationId, List.of(low, high), requestId);
        long sequence = ((Number) conversation.get("last_sequence")).longValue() + 1;
        UUID messageId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO direct_messages
                    (id, tenant_id, conversation_id, sender_user_id, client_message_id, sequence,
                     message_type, content, file_id, voice_duration_seconds)
                VALUES (?, ?, ?, ?, ?, ?, 'VOICE', NULL, ?, ?)
                """, messageId, actor.tenantId(), conversationId, actor.userId(), clientMessageId, sequence,
                fileId, durationSeconds);
        jdbc.update("UPDATE direct_conversations SET last_sequence = ?, updated_at = CURRENT_TIMESTAMP "
                + "WHERE id = ? AND tenant_id = ?", sequence, conversationId, actor.tenantId());
        jdbc.update("UPDATE direct_conversation_members SET last_read_sequence = ? "
                + "WHERE tenant_id = ? AND conversation_id = ? AND user_id = ?", sequence, actor.tenantId(),
                conversationId, actor.userId());
        Message message = requireMessage(actor, conversationId, messageId);
        audit(actor, "DIRECT_VOICE_MESSAGE_SENT", messageId, requestId);
        realtimePublisher.publish(actor.tenantId(), low, "message.created", forViewer(message, low),
                eventKey("message.created", messageId, low));
        realtimePublisher.publish(actor.tenantId(), high, "message.created", forViewer(message, high),
                eventKey("message.created", messageId, high));
        return message;
    }

    @Transactional
    public VoiceHeardReceipt markVoiceHeard(AuthPrincipal actor, UUID conversationId, UUID messageId,
            String requestId) {
        Message message = requireMessage(actor, conversationId, messageId);
        if (!"VOICE".equals(message.messageType()) || message.recalledAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前消息不是可播放语音");
        }
        if (!actor.userId().equals(message.senderUserId())) {
            int inserted = jdbc.update("""
                    INSERT INTO voice_message_heard_receipts
                        (tenant_id, conversation_type, conversation_id, message_id, user_id)
                    VALUES (?, 'DIRECT', ?, ?, ?) ON CONFLICT DO NOTHING
                    """, actor.tenantId(), conversationId, messageId, actor.userId());
            if (inserted == 1) audit(actor, "DIRECT_VOICE_MESSAGE_HEARD", messageId, requestId);
        }
        Instant heardAt = jdbc.query("""
                SELECT heard_at FROM voice_message_heard_receipts
                WHERE tenant_id = ? AND conversation_type = 'DIRECT' AND message_id = ? AND user_id = ?
                """, (rs, row) -> rs.getTimestamp("heard_at").toInstant(), actor.tenantId(), messageId,
                actor.userId()).stream().findFirst().orElseGet(Instant::now);
        return new VoiceHeardReceipt(messageId, actor.userId(), heardAt);
    }

    @Transactional
    public ReadReceipt markRead(AuthPrincipal actor, UUID conversationId, long sequence, String requestId) {
        requireMember(actor, conversationId);
        Long lastSequence = jdbc.queryForObject("SELECT last_sequence FROM direct_conversations "
                + "WHERE id = ? AND tenant_id = ?", Long.class, conversationId, actor.tenantId());
        long boundedSequence = Math.min(Math.max(sequence, 0), lastSequence == null ? 0 : lastSequence);
        jdbc.update("""
                UPDATE direct_conversation_members
                SET last_read_sequence = GREATEST(last_read_sequence, ?)
                WHERE tenant_id = ? AND conversation_id = ? AND user_id = ?
                """, boundedSequence, actor.tenantId(), conversationId, actor.userId());
        long effectiveSequence = jdbc.queryForObject("SELECT last_read_sequence FROM direct_conversation_members "
                + "WHERE tenant_id = ? AND conversation_id = ? AND user_id = ?", Long.class, actor.tenantId(),
                conversationId, actor.userId());
        audit(actor, "DIRECT_MESSAGES_READ", conversationId, requestId);
        ReadReceipt receipt = new ReadReceipt(conversationId, actor.userId(), effectiveSequence);
        UUID peerUserId = jdbc.queryForObject("""
                SELECT CASE WHEN participant_low_id = ? THEN participant_high_id ELSE participant_low_id END
                FROM direct_conversations WHERE id = ? AND tenant_id = ?
                """, UUID.class, actor.userId(), conversationId, actor.tenantId());
        realtimePublisher.publish(actor.tenantId(), actor.userId(), "conversation.read", receipt,
                eventKey("conversation.read", conversationId, actor.userId(), effectiveSequence, actor.userId()));
        realtimePublisher.publish(actor.tenantId(), peerUserId, "conversation.read", receipt,
                eventKey("conversation.read", conversationId, actor.userId(), effectiveSequence, peerUserId));
        return receipt;
    }

    private Conversation conversation(AuthPrincipal actor, UUID conversationId) {
        return conversations(actor).stream().filter(value -> value.id().equals(conversationId)).findFirst()
                .orElseThrow(() -> notFound("单聊会话不存在"));
    }

    private List<Message> findByClientMessageId(AuthPrincipal actor, UUID conversationId, UUID clientMessageId) {
        return jdbc.query("""
                SELECT id, tenant_id, conversation_id, sender_user_id, client_message_id, sequence, message_type,
                       content, file_id, voice_duration_seconds, reply_to_message_id, important, edited_at,
                       recalled_at, created_at
                FROM direct_messages
                WHERE tenant_id = ? AND conversation_id = ? AND sender_user_id = ? AND client_message_id = ?
                """, (rs, row) -> message(rs, actor.userId()), actor.tenantId(), conversationId, actor.userId(),
                clientMessageId);
    }

    private Message message(java.sql.ResultSet rs, UUID viewerUserId) throws java.sql.SQLException {
        UUID senderUserId = rs.getObject("sender_user_id", UUID.class);
        UUID messageId = rs.getObject("id", UUID.class);
        boolean heardByMe = senderUserId.equals(viewerUserId) || !"VOICE".equals(rs.getString("message_type"))
                || voiceHeard(rs.getObject("tenant_id", UUID.class), messageId, viewerUserId);
        return new Message(rs.getObject("id", UUID.class), rs.getObject("conversation_id", UUID.class),
                senderUserId, rs.getObject("client_message_id", UUID.class),
                rs.getLong("sequence"), rs.getString("message_type"), rs.getObject("file_id", UUID.class),
                (Integer) rs.getObject("voice_duration_seconds"), heardByMe,
                rs.getObject("reply_to_message_id", UUID.class),
                rs.getBoolean("important"), rs.getTimestamp("edited_at") == null ? null
                        : rs.getTimestamp("edited_at").toInstant(),
                rs.getTimestamp("recalled_at") == null ? null : rs.getTimestamp("recalled_at").toInstant(),
                rs.getTimestamp("recalled_at") == null ? rs.getString("content") : null,
                rs.getTimestamp("created_at").toInstant());
    }

    @Override
    @Transactional(readOnly = true)
    public List<Message> messageContext(AuthPrincipal actor, UUID conversationId, UUID messageId) {
        long anchor = requireMessage(actor, conversationId, messageId).sequence();
        // Select the nearest surviving rows, not a numeric offset: retention may leave gaps.
        Long first = jdbc.queryForObject("""
                SELECT MIN(sequence) FROM (
                    SELECT sequence FROM direct_messages
                    WHERE tenant_id=? AND conversation_id=? AND sequence<=?
                    ORDER BY sequence DESC LIMIT 31
                ) preceding_messages
                """, Long.class, actor.tenantId(), conversationId, anchor);
        if (first == null) throw notFound("消息不存在");
        List<Message> window = messages(actor, conversationId, first - 1, 61);
        if (window.stream().noneMatch(message -> message.id().equals(messageId))) {
            throw notFound("消息不存在");
        }
        return window;
    }

    private Message requireMessage(AuthPrincipal actor, UUID conversationId, UUID messageId) {
        requireMember(actor, conversationId);
        return jdbc.query("""
                SELECT id, tenant_id, conversation_id, sender_user_id, client_message_id, sequence, message_type,
                       content, file_id, voice_duration_seconds, reply_to_message_id, important, edited_at,
                       recalled_at, created_at
                FROM direct_messages WHERE tenant_id = ? AND conversation_id = ? AND id = ?
                """, (rs, row) -> message(rs, actor.userId()), actor.tenantId(), conversationId, messageId)
                .stream().findFirst()
                .orElseThrow(() -> notFound("消息不存在"));
    }

    private boolean voiceHeard(UUID tenantId, UUID messageId, UUID viewerUserId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM voice_message_heard_receipts
                WHERE tenant_id = ? AND conversation_type = 'DIRECT' AND message_id = ? AND user_id = ?
                """, Integer.class, tenantId, messageId, viewerUserId);
        return count != null && count > 0;
    }

    private Message forViewer(Message message, UUID viewerUserId) {
        return new Message(message.id(), message.conversationId(), message.senderUserId(), message.clientMessageId(),
                message.sequence(), message.messageType(), message.fileId(), message.voiceDurationSeconds(),
                !"VOICE".equals(message.messageType()) || message.senderUserId().equals(viewerUserId),
                message.replyToMessageId(), message.important(), message.editedAt(), message.recalledAt(),
                message.content(), message.createdAt());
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

    private Map<String, Object> requireOwnedMessage(AuthPrincipal actor, UUID conversationId, UUID messageId) {
        requireMember(actor, conversationId);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT sender_user_id, message_type, content, created_at, recalled_at
                FROM direct_messages WHERE tenant_id = ? AND conversation_id = ? AND id = ?
                """, actor.tenantId(), conversationId, messageId);
        if (rows.isEmpty()) throw notFound("消息不存在");
        if (!actor.userId().equals(rows.getFirst().get("sender_user_id"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只能操作自己发送的消息");
        }
        return rows.getFirst();
    }

    private MessagePolicy policy(AuthPrincipal actor) {
        MessagePolicyReader.Policy policy = messagePolicies.behaviorFor(actor.tenantId());
        return new MessagePolicy(policy.recallMinutes(), policy.editEnabled(), policy.editMinutes());
    }

    private void requireMember(AuthPrincipal actor, UUID conversationId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM direct_conversation_members
                WHERE tenant_id = ? AND conversation_id = ? AND user_id = ?
                """, Integer.class, actor.tenantId(), conversationId, actor.userId());
        if (count == null || count == 0) {
            throw notFound("单聊会话不存在");
        }
    }

    private List<UUID> directParticipantIds(AuthPrincipal actor, UUID conversationId) {
        return jdbc.queryForList("""
                SELECT user_id FROM direct_conversation_members
                WHERE tenant_id = ? AND conversation_id = ?
                """, UUID.class, actor.tenantId(), conversationId);
    }

    private void requireActiveUser(UUID tenantId, UUID userId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM identity_user_projection WHERE tenant_id = ? AND id = ? "
                + "AND status = 'ACTIVE'", Integer.class, tenantId, userId);
        if (count == null || count == 0) {
            throw notFound("租户内成员不存在");
        }
    }

    private void requireContactAllowed(UUID tenantId, UUID actorUserId, UUID peerUserId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM contact_preferences
                WHERE tenant_id = ? AND blocked = TRUE
                  AND ((owner_user_id = ? AND contact_user_id = ?)
                    OR (owner_user_id = ? AND contact_user_id = ?))
                """, Integer.class, tenantId, actorUserId, peerUserId, peerUserId, actorUserId);
        if (count != null && count > 0) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "外部联系人关系已被拉黑，不能发送新消息");
        }
    }

    private void audit(AuthPrincipal actor, String eventType, UUID targetId, String requestId) {
        auditLog.append(actor, eventType, "DIRECT_MESSAGE", targetId, requestId);
    }

    private String eventKey(Object... parts) {
        return String.join(":", java.util.Arrays.stream(parts).map(String::valueOf).toList());
    }

    private ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }

    
    
    
    
    
    
    private record MessagePolicy(int recallMinutes, boolean editEnabled, int editMinutes) { }
}
