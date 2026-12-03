package com.haochat.messaging;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.TokenHasher;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RealtimeTicketService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final RealtimeTicketRepository tickets;

    public RealtimeTicketService(RealtimeTicketRepository tickets) {
        this.tickets = tickets;
    }

    @Transactional
    public Ticket issue(AuthPrincipal principal) {
        tickets.deleteExpired();
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = Instant.now().plusSeconds(60);
        tickets.create(TokenHasher.sha256(value), principal, expiresAt);
        return new Ticket(value, expiresAt);
    }

    @Transactional
    public Optional<AuthPrincipal> consume(String ticket) {
        if (ticket == null || ticket.isBlank()) {
            return Optional.empty();
        }
        return tickets.consumeActive(TokenHasher.sha256(ticket));
    }

    public record Ticket(String ticket, Instant expiresAt) { }
}
