package com.haochat.notification;

import java.util.List;
import java.util.UUID;

public interface NotificationRepository {
    UUID create(UUID tenantId, UUID userId, String type, UUID actorUserId, String resourceType,
            UUID resourceId, String bodyPreview);
    List<NotificationService.Notification> findForUser(UUID tenantId, UUID userId, boolean unreadOnly, int limit);
    void markRead(UUID tenantId, UUID userId, UUID notificationId);
    int markAllRead(UUID tenantId, UUID userId);
}
