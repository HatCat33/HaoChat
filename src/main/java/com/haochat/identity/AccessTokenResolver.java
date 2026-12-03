package com.haochat.identity;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class AccessTokenResolver {

    private static final Duration DEVICE_TOUCH_INTERVAL = Duration.ofSeconds(30);

    private final IdentitySessionRepository sessions;
    private final ConcurrentHashMap<UUID, Instant> lastDeviceTouches = new ConcurrentHashMap<>();

    public AccessTokenResolver(IdentitySessionRepository sessions) {
        this.sessions = sessions;
    }

    public Optional<AuthPrincipal> resolve(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String tokenHash = TokenHasher.sha256(token);
        Optional<IdentitySessionRepository.ResolvedSession> resolved = sessions.findActiveByAccessTokenHash(tokenHash);
        resolved.ifPresent(this::touchDeviceIfDue);
        return resolved.map(IdentitySessionRepository.ResolvedSession::principal);
    }

    private void touchDeviceIfDue(IdentitySessionRepository.ResolvedSession session) {
        Instant now = Instant.now();
        Instant previous = lastDeviceTouches.putIfAbsent(session.deviceId(), now);
        if (previous != null && now.isBefore(previous.plus(DEVICE_TOUCH_INTERVAL))) {
            return;
        }
        if (previous != null && !lastDeviceTouches.replace(session.deviceId(), previous, now)) {
            return;
        }
        sessions.touchDevice(session.deviceId(), session.principal().tenantId(), session.principal().userId());
        if (lastDeviceTouches.size() > 10_000) {
            lastDeviceTouches.entrySet().removeIf(entry -> entry.getValue().isBefore(now.minus(Duration.ofMinutes(5))));
        }
    }
}
