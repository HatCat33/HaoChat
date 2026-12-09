package com.haochat.messaging.infrastructure;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public record RealtimeEnvelope(UUID eventId, UUID tenantId, UUID targetUserId, String type,
        int version, Instant createdAt, JsonNode payload) { }
