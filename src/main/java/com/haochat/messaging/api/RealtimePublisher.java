package com.haochat.messaging.api;

import java.util.UUID;

public interface RealtimePublisher {

    void publish(UUID tenantId, UUID userId, String type, Object payload, String idempotencyKey);
}
