package com.haochat.identity;

import java.util.UUID;

public record AuthPrincipal(UUID tenantId, UUID userId, String username, String displayName, String role,
        UUID deviceId, UUID sessionId) {
    public AuthPrincipal(UUID tenantId, UUID userId, String username, String displayName, String role) {
        this(tenantId, userId, username, displayName, role, null, null);
    }
    public AuthPrincipal(UUID tenantId, UUID userId, String username, String displayName, String role,
            UUID deviceId) {
        this(tenantId, userId, username, displayName, role, deviceId, null);
    }
    public boolean isTenantAdmin() {
        return "TENANT_ADMIN".equals(role);
    }
}
