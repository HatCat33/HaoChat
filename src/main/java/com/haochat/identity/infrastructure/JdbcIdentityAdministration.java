package com.haochat.identity.infrastructure;

import com.haochat.identity.api.IdentityAdministration;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcIdentityAdministration implements IdentityAdministration {
    private final JdbcTemplate jdbc;

    public JdbcIdentityAdministration(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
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
    public boolean changeTenantStatus(UUID tenantId, String status) {
        return jdbc.update("UPDATE tenants SET status = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                status, tenantId) > 0;
    }
}
