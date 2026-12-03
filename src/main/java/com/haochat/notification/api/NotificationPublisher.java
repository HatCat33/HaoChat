package com.haochat.notification.api;

import java.util.UUID;

public interface NotificationPublisher {

    void publish(UUID tenantId, UUID userId, String type, UUID actorUserId, String resourceType, UUID resourceId);

    void publish(UUID tenantId, UUID userId, String type, UUID actorUserId, String resourceType, UUID resourceId,
            String bodyPreview);
}
