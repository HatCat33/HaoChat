package com.haochat.shared.audit;

import com.haochat.identity.AuthPrincipal;
import java.util.Map;
import java.util.UUID;

public interface AuditLogPort {
    void append(AuthPrincipal actor, String eventType, String targetType, String targetId, String requestId);
    void append(AuthPrincipal actor, String eventType, String targetType, String targetId, String requestId,
            Map<String, ?> metadata);
    void append(AuditEntry entry);

    default void append(AuthPrincipal actor, String eventType, String targetType, UUID targetId, String requestId) {
        append(actor, eventType, targetType, targetId.toString(), requestId);
    }

    record AuditEntry(UUID tenantId, UUID actorUserId, UUID deviceId, UUID sessionId, String eventType,
            String targetType, String targetId, String requestId, Map<String, ?> metadata) {
        public AuditEntry(UUID tenantId, UUID actorUserId, UUID deviceId, UUID sessionId, String eventType,
                String targetType, String targetId, String requestId) {
            this(tenantId, actorUserId, deviceId, sessionId, eventType, targetType, targetId, requestId, Map.of());
        }
    }
}
