package com.haochat.notification.infrastructure;

import com.haochat.collaboration.MessagePolicyReader;
import com.haochat.notification.NotificationRepository;
import com.haochat.notification.NotificationService;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcNotificationRepository implements NotificationRepository {
    private final JdbcTemplate jdbc;
    private final MessagePolicyReader messagePolicies;

    public JdbcNotificationRepository(JdbcTemplate jdbc, MessagePolicyReader messagePolicies) {
        this.jdbc = jdbc;
        this.messagePolicies = messagePolicies;
    }

    @Override
    public UUID create(UUID tenantId, UUID userId, String type, UUID actorUserId, String resourceType,
            UUID resourceId, String bodyPreview) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO in_app_notifications
                    (id, tenant_id, user_id, notification_type, actor_user_id, resource_type, resource_id,
                     body_preview)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, tenantId, userId, type, actorUserId, resourceType, resourceId,
                bodyPreview == null ? null : bodyPreview.substring(0, Math.min(bodyPreview.length(), 120)));
        return id;
    }

    @Override
    public List<NotificationService.Notification> findForUser(UUID tenantId, UUID userId, boolean unreadOnly,
            int limit) {
        boolean previewEnabled = messagePolicies.behaviorFor(tenantId).notificationPreviewEnabled();
        return jdbc.query("""
                SELECT n.id, n.notification_type, n.actor_user_id, actor.display_name actor_display_name,
                       n.resource_type, n.resource_id, n.body_preview,
                       n.read_at, n.created_at
                FROM in_app_notifications n
                LEFT JOIN identity_user_projection actor ON actor.tenant_id = n.tenant_id AND actor.id = n.actor_user_id
                WHERE n.tenant_id = ? AND n.user_id = ? AND (? = FALSE OR n.read_at IS NULL)
                ORDER BY n.created_at DESC, n.id DESC LIMIT ?
                """, (rs, row) -> new NotificationService.Notification(rs.getObject("id", UUID.class),
                        rs.getString("notification_type"), rs.getObject("actor_user_id", UUID.class),
                        rs.getString("actor_display_name"), rs.getString("resource_type"),
                        rs.getObject("resource_id", UUID.class), previewEnabled ? rs.getString("body_preview") : null,
                        rs.getTimestamp("read_at") == null ? null : rs.getTimestamp("read_at").toInstant(),
                        rs.getTimestamp("created_at").toInstant(), null), tenantId, userId, unreadOnly, limit);
    }

    @Override
    public void markRead(UUID tenantId, UUID userId, UUID notificationId) {
        jdbc.update("""
                UPDATE in_app_notifications SET read_at = COALESCE(read_at, CURRENT_TIMESTAMP)
                WHERE tenant_id = ? AND user_id = ? AND id = ?
                """, tenantId, userId, notificationId);
    }

    @Override
    public int markAllRead(UUID tenantId, UUID userId) {
        return jdbc.update("""
                UPDATE in_app_notifications SET read_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND user_id = ? AND read_at IS NULL
                """, tenantId, userId);
    }
}
