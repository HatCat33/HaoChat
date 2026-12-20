package com.haochat.identity.infrastructure;

import com.haochat.identity.api.IdentityAdministration;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcIdentityAdministration implements IdentityAdministration {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    public JdbcIdentityAdministration(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public UUID provisionBotIdentity(UUID tenantId, UUID requestedUserId, String username, String displayName) {
        return jdbc.queryForObject("""
                INSERT INTO users
                    (id, tenant_id, username, display_name, password_hash, status, role, identity_type)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'MEMBER', 'BOT')
                ON CONFLICT (tenant_id, username) DO UPDATE
                    SET display_name = EXCLUDED.display_name, updated_at = CURRENT_TIMESTAMP
                    WHERE users.identity_type = 'BOT'
                RETURNING id
                """, UUID.class, requestedUserId, tenantId, username, displayName,
                passwordEncoder.encode(UUID.randomUUID() + ":bot-login-disabled"));
    }

    @Override
    public void updateOrganizationProfile(UUID tenantId, UUID userId, String employeeNo, String phone, String email,
            UUID managerUserId) {
        jdbc.update("""
                UPDATE users SET employee_no = ?, phone = ?, email = ?, manager_user_id = ?,
                    updated_at = CURRENT_TIMESTAMP WHERE id = ? AND tenant_id = ?
                """, employeeNo, phone, email, managerUserId, userId, tenantId);
    }

    @Override
    public void updateMemberClassification(UUID tenantId, UUID userId, String memberType,
            String externalOrganization) {
        jdbc.update("""
                UPDATE users SET member_type = ?, external_organization = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND tenant_id = ?
                """, memberType, externalOrganization, userId, tenantId);
    }

    @Override
    public boolean changeTenantStatus(UUID tenantId, String status) {
        return jdbc.update("UPDATE tenants SET status = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                status, tenantId) > 0;
    }

    @Override
    public boolean isTrustedNormalDevice(UUID tenantId, UUID userId, UUID deviceId) {
        if (deviceId == null) return false;
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM account_devices
                WHERE id = ? AND tenant_id = ? AND user_id = ?
                  AND trust_status = 'TRUSTED' AND risk_status = 'NORMAL' AND disabled_at IS NULL
                """, Integer.class, deviceId, tenantId, userId);
        return count != null && count > 0;
    }
}
