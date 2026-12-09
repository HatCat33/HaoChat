package com.haochat.messaging.api;

import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Delivers a validated realtime event only to WebSocket sessions connected to this application instance. */
public interface LocalRealtimeDelivery {

    void deliver(UUID eventId, UUID tenantId, UUID userId, String type, JsonNode payload);
}
