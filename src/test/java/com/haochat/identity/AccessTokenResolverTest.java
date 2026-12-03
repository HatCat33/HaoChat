package com.haochat.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccessTokenResolverTest {

    @Test
    void repeatedRequestsTouchDeviceOnlyOnceInsideThrottleWindow() {
        IdentitySessionRepository sessions = mock(IdentitySessionRepository.class);
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID deviceId = UUID.randomUUID();
        AuthPrincipal principal = new AuthPrincipal(tenantId, userId, "member", "成员", "MEMBER", deviceId,
                UUID.randomUUID());
        when(sessions.findActiveByAccessTokenHash(TokenHasher.sha256("valid-token")))
                .thenReturn(Optional.of(new IdentitySessionRepository.ResolvedSession(principal, deviceId)));
        AccessTokenResolver resolver = new AccessTokenResolver(sessions);

        assertThat(resolver.resolve("valid-token")).contains(principal);
        assertThat(resolver.resolve("valid-token")).contains(principal);
        assertThat(resolver.resolve("valid-token")).contains(principal);

        verify(sessions, times(1)).touchDevice(deviceId, tenantId, userId);
    }
}
