package com.haochat.notification;

import com.haochat.identity.AuthPrincipal;
import com.haochat.messaging.api.RealtimePublisher;
import com.haochat.notification.api.NotificationPublisher;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService implements NotificationPublisher {

    private final NotificationRepository notifications;
    private final RealtimePublisher realtimePublisher;

    public NotificationService(NotificationRepository notifications, RealtimePublisher realtimePublisher) {
        this.notifications = notifications;
        this.realtimePublisher = realtimePublisher;
    }

    @Override
    @Transactional
    public void publish(UUID tenantId, UUID userId, String type, UUID actorUserId, String resourceType,
            UUID resourceId) {
        publish(tenantId, userId, type, actorUserId, resourceType, resourceId, null);
    }

    @Override
    @Transactional
    public void publish(UUID tenantId, UUID userId, String type, UUID actorUserId, String resourceType,
            UUID resourceId, String bodyPreview) {
        UUID id = notifications.create(tenantId, userId, type, actorUserId, resourceType, resourceId, bodyPreview);
        realtimePublisher.publish(tenantId, userId, "notification.created",
                Map.of("notificationId", id, "notificationType", type),
                "notification.created:" + id + ":" + userId);
    }

    public List<Notification> notifications(AuthPrincipal actor, boolean unreadOnly, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return notifications.findForUser(actor.tenantId(), actor.userId(), unreadOnly, safeLimit);
    }

    @Transactional
    public NotificationRead markRead(AuthPrincipal actor, UUID notificationId) {
        notifications.markRead(actor.tenantId(), actor.userId(), notificationId);
        return new NotificationRead(notificationId, true);
    }

    @Transactional
    public NotificationRead markAllRead(AuthPrincipal actor) {
        int count = notifications.markAllRead(actor.tenantId(), actor.userId());
        return new NotificationRead(null, true, count);
    }

    public record Notification(UUID id, String type, UUID actorUserId, String actorDisplayName,
            String resourceType, UUID resourceId, String bodyPreview, Instant readAt, Instant createdAt) { }
    public record NotificationRead(UUID notificationId, boolean read, int affected) {
        public NotificationRead(UUID notificationId, boolean read) {
            this(notificationId, read, 1);
        }
    }
}
