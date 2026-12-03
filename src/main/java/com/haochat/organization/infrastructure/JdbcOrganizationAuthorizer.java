package com.haochat.organization.infrastructure;

import com.haochat.identity.AuthPrincipal;
import com.haochat.organization.OrganizationAuthorizer;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Component;

@Component
public class JdbcOrganizationAuthorizer extends OrganizationAuthorizer {

    private final JdbcTemplate jdbc;

    public JdbcOrganizationAuthorizer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void requireTenantAdministrator(AuthPrincipal principal) {
        if (!principal.isTenantAdmin()) {
            throw denied();
        }
    }

    public void require(AuthPrincipal principal, String permission, UUID departmentId) {
        require(principal, permission, departmentId, null);
    }

    public void require(AuthPrincipal principal, String permission, UUID departmentId, UUID targetUserId) {
        if (principal.isTenantAdmin()) {
            return;
        }
        List<Map<String, Object>> grants = jdbc.queryForList("""
                SELECT a.scope_type, a.scope_department_id
                FROM organization_role_assignments a
                JOIN organization_role_permissions p ON p.role_id = a.role_id
                WHERE a.tenant_id = ? AND a.user_id = ? AND p.permission_code = ?
                """, principal.tenantId(), principal.userId(), permission);
        boolean allowed = grants.stream()
                .anyMatch(grant -> scopeIncludes(principal, grant, departmentId, targetUserId));
        if (!allowed) {
            throw denied();
        }
    }

    public boolean can(AuthPrincipal principal, String permission, UUID departmentId) {
        return can(principal, permission, departmentId, null);
    }

    public boolean can(AuthPrincipal principal, String permission, UUID departmentId, UUID targetUserId) {
        try {
            require(principal, permission, departmentId, targetUserId);
            return true;
        } catch (ResponseStatusException exception) {
            return false;
        }
    }

    private boolean scopeIncludes(AuthPrincipal principal, Map<String, Object> grant, UUID departmentId,
            UUID targetUserId) {
        String scopeType = (String) grant.get("scope_type");
        if ("TENANT".equals(scopeType)) {
            return true;
        }
        if ("SELF".equals(scopeType)) {
            return principal.userId().equals(targetUserId);
        }
        if (!"DEPARTMENT".equals(scopeType) || departmentId == null) {
            return false;
        }
        UUID scopeDepartmentId = (UUID) grant.get("scope_department_id");
        Integer count = jdbc.queryForObject("""
                WITH RECURSIVE subtree AS (
                    SELECT id FROM departments WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'
                    UNION ALL
                    SELECT d.id FROM departments d JOIN subtree s ON d.parent_id = s.id
                    WHERE d.tenant_id = ? AND d.status = 'ACTIVE'
                )
                SELECT COUNT(*) FROM subtree WHERE id = ?
                """, Integer.class, scopeDepartmentId, principal.tenantId(), principal.tenantId(), departmentId);
        return count != null && count > 0;
    }

    private ResponseStatusException denied() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "没有该组织范围的操作权限");
    }
}
