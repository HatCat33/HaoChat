package com.haochat.identity.infrastructure;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentitySessionRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcIdentitySessionRepository implements IdentitySessionRepository {
    private final JdbcTemplate jdbc;

    public JdbcIdentitySessionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ResolvedSession> findActiveByAccessTokenHash(String accessTokenHash) {
        return jdbc.query("""
                SELECT s.id session_id, s.tenant_id, s.user_id, s.device_id, u.username, u.display_name, u.role
                FROM auth_sessions s JOIN users u ON u.id = s.user_id
                JOIN tenants t ON t.id = s.tenant_id
                JOIN account_devices d ON d.id = s.device_id AND d.tenant_id = s.tenant_id
                WHERE s.access_token_hash = ? AND s.revoked_at IS NULL
                  AND s.access_expires_at > CURRENT_TIMESTAMP
                  AND u.status = 'ACTIVE' AND t.status = 'ACTIVE' AND d.trust_status = 'TRUSTED'
                """, rs -> rs.next()
                ? Optional.of(new ResolvedSession(new AuthPrincipal(rs.getObject("tenant_id", UUID.class),
                        rs.getObject("user_id", UUID.class), rs.getString("username"),
                        rs.getString("display_name"), rs.getString("role"),
                        rs.getObject("device_id", UUID.class), rs.getObject("session_id", UUID.class)),
                        rs.getObject("device_id", UUID.class)))
                : Optional.empty(), accessTokenHash);
    }

    @Override
    public void touchDevice(UUID deviceId, UUID tenantId, UUID userId) {
        jdbc.update("""
                UPDATE account_devices SET last_active_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND tenant_id = ? AND user_id = ?
                """, deviceId, tenantId, userId);
    }
}
