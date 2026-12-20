package com.haochat.notification;

import com.haochat.identity.AuthPrincipal;
import com.haochat.group.api.GroupNotificationLinks;
import com.haochat.messaging.api.RealtimePublisher;
import com.haochat.notification.api.NotificationPublisher;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService implements NotificationPublisher {

    private final NotificationRepository notifications;
    private final RealtimePublisher realtimePublisher;
    private final GroupNotificationLinks groupLinks;

    public NotificationService(NotificationRepository notifications, RealtimePublisher realtimePublisher,
            GroupNotificationLinks groupLinks) {
        this.notifications = notifications;
        this.realtimePublisher = realtimePublisher;
        this.groupLinks = groupLinks;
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
        List<Notification> page = notifications.findForUser(actor.tenantId(), actor.userId(), unreadOnly, safeLimit);
        var ids = page.stream().filter(Notification::isGroupMention).map(Notification::resourceId)
                .collect(Collectors.toUnmodifiableSet());
        if (ids.isEmpty()) return page;
        var links = groupLinks.visibleLinks(actor, ids);
        return page.stream().map(item -> item.isGroupMention()
                ? item.withCurrentLink(links.get(item.resourceId())) : item).toList();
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
            String resourceType, UUID resourceId, String bodyPreview, Instant readAt, Instant createdAt, UUID groupId) {
        boolean isGroupMention() {
            return "MESSAGE".equals(resourceType) && ("GROUP_MENTION".equals(type) || "GROUP_MENTION_ALL".equals(type));
        }

        Notification withCurrentLink(GroupNotificationLinks.Link link) {
            return new Notification(id, type, actorUserId, actorDisplayName, resourceType, resourceId,
                    link != null && link.allowOriginalPreview() ? bodyPreview : null, readAt, createdAt,
                    link == null ? null : link.groupId());
        }

        Notification withoutBodyPreview() {
            return new Notification(id, type, actorUserId, actorDisplayName, resourceType, resourceId, null,
                    readAt, createdAt, groupId);
        }
    }
    public record NotificationRead(UUID notificationId, boolean read, int affected) {
        public NotificationRead(UUID notificationId, boolean read) {
            this(notificationId, read, 1);
        }
    }
}
