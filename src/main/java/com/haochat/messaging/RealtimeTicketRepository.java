package com.haochat.messaging;

import com.haochat.identity.AuthPrincipal;
import java.time.Instant;
import java.util.Optional;

public interface RealtimeTicketRepository {
    void deleteExpired();
    void create(String ticketHash, AuthPrincipal principal, Instant expiresAt);
    Optional<AuthPrincipal> consumeActive(String ticketHash);
}
