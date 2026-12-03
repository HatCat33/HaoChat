package com.haochat.identity;

import java.util.UUID;

public record UserAccessRevokedEvent(UUID tenantId, UUID userId, UUID deviceId, UUID sessionId) {
    public UserAccessRevokedEvent(UUID tenantId, UUID userId) {
        this(tenantId, userId, null, null);
    }
    public UserAccessRevokedEvent(UUID tenantId, UUID userId, UUID deviceId) {
        this(tenantId, userId, deviceId, null);
    }
}
