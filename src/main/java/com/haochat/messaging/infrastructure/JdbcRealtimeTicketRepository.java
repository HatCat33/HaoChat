package com.haochat.messaging.infrastructure;

import com.haochat.identity.AuthPrincipal;
import com.haochat.messaging.RealtimeTicketRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcRealtimeTicketRepository implements RealtimeTicketRepository {
    private final JdbcTemplate jdbc;

    public JdbcRealtimeTicketRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void deleteExpired() {
        jdbc.update("DELETE FROM realtime_connection_tickets WHERE expires_at < CURRENT_TIMESTAMP "
                + "OR consumed_at < CURRENT_TIMESTAMP - INTERVAL '1 hour'");
    }

    @Override
    public void create(String ticketHash, AuthPrincipal principal, Instant expiresAt) {
        jdbc.update("""
                INSERT INTO realtime_connection_tickets
                    (ticket_hash, tenant_id, user_id, device_id, session_id, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, ticketHash, principal.tenantId(), principal.userId(), principal.deviceId(),
                principal.sessionId(), Timestamp.from(expiresAt));
    }

    @Override
    public Optional<AuthPrincipal> consumeActive(String ticketHash) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT rt.tenant_id, rt.user_id, rt.device_id, rt.session_id, u.username, u.display_name, u.role
                FROM realtime_connection_tickets rt
                JOIN identity_user_projection u ON u.id = rt.user_id AND u.tenant_id = rt.tenant_id
                JOIN identity_tenant_projection t ON t.id = rt.tenant_id
                LEFT JOIN account_devices d ON d.id = rt.device_id AND d.tenant_id = rt.tenant_id
                LEFT JOIN auth_sessions s ON s.id = rt.session_id AND s.tenant_id = rt.tenant_id
                WHERE rt.ticket_hash = ? AND rt.consumed_at IS NULL AND rt.expires_at > CURRENT_TIMESTAMP
                  AND u.status = 'ACTIVE' AND t.status = 'ACTIVE'
                  AND (rt.device_id IS NULL OR d.trust_status = 'TRUSTED')
                  AND (rt.session_id IS NULL OR (s.revoked_at IS NULL AND s.access_expires_at > CURRENT_TIMESTAMP))
                FOR UPDATE OF rt
                """, ticketHash);
        if (rows.isEmpty()) return Optional.empty();
        int changed = jdbc.update("UPDATE realtime_connection_tickets SET consumed_at = CURRENT_TIMESTAMP "
                + "WHERE ticket_hash = ? AND consumed_at IS NULL", ticketHash);
        if (changed != 1) return Optional.empty();
        Map<String, Object> row = rows.getFirst();
        return Optional.of(new AuthPrincipal((UUID) row.get("tenant_id"), (UUID) row.get("user_id"),
                (String) row.get("username"), (String) row.get("display_name"), (String) row.get("role"),
                (UUID) row.get("device_id"), (UUID) row.get("session_id")));
    }
}
