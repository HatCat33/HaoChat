package com.haochat.integration;

import java.util.Set;
import java.util.UUID;

public record MachinePrincipal(UUID tenantId, UUID applicationId, UUID credentialId, Set<String> scopes,
        String displayName, String sourceIp, int appRateLimitPerMinute, int tenantRateLimitPerMinute) {
    public MachinePrincipal {
        scopes = Set.copyOf(scopes);
    }

    public boolean hasScope(String scope) {
        return scopes.contains(scope);
    }
}
