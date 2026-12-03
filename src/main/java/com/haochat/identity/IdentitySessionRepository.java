package com.haochat.identity;

import java.util.Optional;
import java.util.UUID;

public interface IdentitySessionRepository {
    Optional<ResolvedSession> findActiveByAccessTokenHash(String accessTokenHash);
    void touchDevice(UUID deviceId, UUID tenantId, UUID userId);

    record ResolvedSession(AuthPrincipal principal, UUID deviceId) { }
}
