package com.haochat.organization.infrastructure;

import com.haochat.organization.OrganizationReportingScope;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcOrganizationReportingScope implements OrganizationReportingScope {
    private final JdbcTemplate jdbc;

    public JdbcOrganizationReportingScope(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<UUID> activeUserIds(UUID tenantId) {
        return jdbc.queryForList("""
                SELECT id FROM identity_user_projection
                WHERE tenant_id = ? AND status = 'ACTIVE' ORDER BY id
                """, UUID.class, tenantId);
    }

    @Override
    public boolean activeUserExists(UUID tenantId, UUID userId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM identity_user_projection
                WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE'
                """, Integer.class, tenantId, userId);
        return count != null && count > 0;
    }

    @Override
    public boolean activeDepartmentExists(UUID tenantId, UUID departmentId) {
        if (departmentId == null) return false;
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM departments
                WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'
                """, Integer.class, departmentId, tenantId);
        return count != null && count > 0;
    }

    @Override
    public List<UUID> activeUserIdsIncludingDepartmentDescendants(UUID tenantId, UUID departmentId) {
        return jdbc.queryForList("""
                WITH RECURSIVE subtree AS (
                    SELECT id FROM departments WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'
                    UNION ALL SELECT d.id FROM departments d JOIN subtree s ON d.parent_id = s.id
                    WHERE d.tenant_id = ? AND d.status = 'ACTIVE'
                )
                SELECT DISTINCT m.user_id FROM department_memberships m JOIN subtree s ON s.id = m.department_id
                JOIN identity_user_projection u ON u.id = m.user_id AND u.tenant_id = m.tenant_id
                WHERE m.tenant_id = ? AND u.status = 'ACTIVE' ORDER BY m.user_id
                """, UUID.class, departmentId, tenantId, tenantId, tenantId);
    }
}
