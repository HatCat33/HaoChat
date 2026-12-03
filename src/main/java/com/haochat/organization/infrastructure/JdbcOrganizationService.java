package com.haochat.organization.infrastructure;



import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import com.haochat.organization.OrganizationService;
import com.haochat.organization.OrganizationAuthorizer;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.api.IdentityAdministration;
import com.haochat.shared.audit.AuditLogPort;
import com.haochat.shared.audit.AuditQueryPort;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.time.Instant;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JdbcOrganizationService extends OrganizationService {

    private final JdbcTemplate jdbc;
    private final OrganizationAuthorizer authorizer;
    private final AuditLogPort auditLog;
    private final AuditQueryPort auditQuery;
    private final IdentityAdministration identityAdministration;

    public JdbcOrganizationService(JdbcTemplate jdbc, OrganizationAuthorizer authorizer,
            AuditLogPort auditLog, AuditQueryPort auditQuery, IdentityAdministration identityAdministration) {
        this.jdbc = jdbc;
        this.authorizer = authorizer;
        this.auditLog = auditLog;
        this.auditQuery = auditQuery;
        this.identityAdministration = identityAdministration;
    }

    @Autowired
    public JdbcOrganizationService(OrganizationPersistence persistence, OrganizationAuthorizer authorizer,
            AuditLogPort auditLog, AuditQueryPort auditQuery, IdentityAdministration identityAdministration) {
        this(persistence.jdbc(), authorizer, auditLog, auditQuery, identityAdministration);
    }

    public List<Department> departments(AuthPrincipal principal) {
        return jdbc.query("""
                SELECT id, parent_id, name, sort_order, status FROM departments
                WHERE tenant_id = ? AND status = 'ACTIVE' ORDER BY sort_order, name, id
                """, (rs, row) -> new Department(rs.getObject("id", UUID.class),
                        rs.getObject("parent_id", UUID.class), rs.getString("name"), rs.getInt("sort_order"),
                        rs.getString("status")), principal.tenantId());
    }

    @Transactional
    public Department createDepartment(AuthPrincipal actor, UUID parentId, String name, int sortOrder,
            String requestId) {
        if (parentId == null) {
            authorizer.require(actor, "org.department.manage", null);
        } else {
            requireDepartment(actor.tenantId(), parentId);
            authorizer.require(actor, "org.department.manage", parentId);
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO departments (id, tenant_id, parent_id, name, sort_order) VALUES (?, ?, ?, ?, ?)",
                    id, actor.tenantId(), parentId, name, sortOrder);
        } catch (DuplicateKeyException exception) {
            throw conflict("同级部门名称已存在");
        }
        audit(actor, "DEPARTMENT_CREATED", "DEPARTMENT", id, requestId);
        return new Department(id, parentId, name, sortOrder, "ACTIVE");
    }

    @Transactional
    public Department updateDepartment(AuthPrincipal actor, UUID departmentId, UUID parentId, String name,
            int sortOrder, String requestId) {
        requireDepartment(actor.tenantId(), departmentId);
        authorizer.require(actor, "org.department.manage", departmentId);
        if (departmentId.equals(parentId) || isDescendant(actor.tenantId(), departmentId, parentId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "部门不能移动到自身或其子部门下");
        }
        if (parentId != null) {
            requireDepartment(actor.tenantId(), parentId);
            authorizer.require(actor, "org.department.manage", parentId);
        }
        try {
            jdbc.update("""
                    UPDATE departments SET parent_id = ?, name = ?, sort_order = ?, updated_at = CURRENT_TIMESTAMP
                    WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'
                    """, parentId, name, sortOrder, departmentId, actor.tenantId());
        } catch (DuplicateKeyException exception) {
            throw conflict("同级部门名称已存在");
        }
        audit(actor, "DEPARTMENT_UPDATED", "DEPARTMENT", departmentId, requestId);
        return new Department(departmentId, parentId, name, sortOrder, "ACTIVE");
    }

    @Transactional
    public void archiveDepartment(AuthPrincipal actor, UUID departmentId, String requestId) {
        requireDepartment(actor.tenantId(), departmentId);
        authorizer.require(actor, "org.department.manage", departmentId);
        Integer children = jdbc.queryForObject("SELECT COUNT(*) FROM departments WHERE tenant_id = ? AND parent_id = ? "
                + "AND status = 'ACTIVE'", Integer.class, actor.tenantId(), departmentId);
        Integer members = jdbc.queryForObject("SELECT COUNT(*) FROM department_memberships WHERE tenant_id = ? "
                + "AND department_id = ?", Integer.class, actor.tenantId(), departmentId);
        if ((children != null && children > 0) || (members != null && members > 0)) {
            throw conflict("部门仍有子部门或成员，不能删除");
        }
        jdbc.update("UPDATE departments SET status = 'ARCHIVED', updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                departmentId);
        audit(actor, "DEPARTMENT_ARCHIVED", "DEPARTMENT", departmentId, requestId);
    }

    public List<Position> positions(AuthPrincipal principal) {
        return jdbc.query("SELECT id, name, description, status FROM positions WHERE tenant_id = ? AND status = 'ACTIVE' "
                + "ORDER BY name", (rs, row) -> new Position(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("description"), rs.getString("status")), principal.tenantId());
    }

    @Transactional
    public Position createPosition(AuthPrincipal actor, String name, String description, String requestId) {
        authorizer.require(actor, "org.position.manage", null);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO positions (id, tenant_id, name, description) VALUES (?, ?, ?, ?)", id,
                    actor.tenantId(), name, description);
        } catch (DuplicateKeyException exception) {
            throw conflict("岗位名称已存在");
        }
        audit(actor, "POSITION_CREATED", "POSITION", id, requestId);
        return new Position(id, name, description, "ACTIVE");
    }

    public List<Member> directory(AuthPrincipal principal, String keyword, UUID departmentId) {
        if (departmentId != null) {
            requireDepartment(principal.tenantId(), departmentId);
        }
        String search = keyword == null || keyword.isBlank() ? null : "%" + keyword.trim().toLowerCase() + "%";
        boolean searchSensitive = principal.isTenantAdmin()
                || authorizer.can(principal, "org.member.sensitive.read", departmentId);
        List<Member> members = jdbc.query("""
                SELECT DISTINCT u.id, u.username, u.display_name, u.employee_no, u.phone, u.email, u.status,
                       u.manager_user_id,
                       (SELECT dm.department_id FROM department_memberships dm
                        WHERE dm.user_id = u.id AND dm.tenant_id = u.tenant_id AND dm.is_primary LIMIT 1) primary_department_id
                FROM identity_user_projection u LEFT JOIN department_memberships m ON m.user_id = u.id AND m.tenant_id = u.tenant_id
                WHERE u.tenant_id = ? AND u.status = 'ACTIVE'
                  AND (?::uuid IS NULL OR m.department_id = ?)
                  AND (?::varchar IS NULL OR lower(u.display_name) LIKE ? OR lower(u.username) LIKE ?
                       OR lower(COALESCE(u.employee_no, '')) LIKE ?
                       OR (?::boolean AND (lower(COALESCE(u.phone, '')) LIKE ?
                           OR lower(COALESCE(u.email, '')) LIKE ?)))
                ORDER BY u.display_name, u.id LIMIT 200
                """, (rs, row) -> new Member(rs.getObject("id", UUID.class), rs.getString("username"),
                        rs.getString("display_name"), rs.getString("employee_no"), rs.getString("phone"),
                        rs.getString("email"), rs.getString("status"), rs.getObject("manager_user_id", UUID.class),
                        rs.getObject("primary_department_id", UUID.class)), principal.tenantId(), departmentId,
                departmentId, search, search, search, search, searchSensitive, search, search);
        return members.stream().map(member -> canReadSensitive(principal, member) ? member
                : member.withoutSensitiveFields()).toList();
    }

    @Transactional
    public Member updateMemberOrganization(AuthPrincipal actor, UUID userId, String employeeNo, String phone,
            String email, UUID managerUserId, Collection<UUID> departmentIds, UUID primaryDepartmentId,
            UUID positionId, String requestId) {
        requireUser(actor.tenantId(), userId);
        LinkedHashSet<UUID> uniqueDepartmentIds = new LinkedHashSet<>(departmentIds);
        if (uniqueDepartmentIds.size() != departmentIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "成员部门不能重复");
        }
        List<UUID> existingDepartments = jdbc.queryForList("SELECT department_id FROM department_memberships "
                + "WHERE tenant_id = ? AND user_id = ?", UUID.class, actor.tenantId(), userId);
        if (existingDepartments.isEmpty() && !actor.isTenantAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有企业管理员可首次分配成员部门");
        }
        existingDepartments.forEach(id -> authorizer.require(actor, "org.member.manage", id));
        uniqueDepartmentIds.forEach(id -> {
            requireDepartment(actor.tenantId(), id);
            authorizer.require(actor, "org.member.manage", id);
        });
        if (primaryDepartmentId != null && !uniqueDepartmentIds.contains(primaryDepartmentId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "主部门必须包含在成员部门列表中");
        }
        if (positionId != null) {
            requirePosition(actor.tenantId(), positionId);
        }
        if (managerUserId != null) {
            requireUser(actor.tenantId(), managerUserId);
        }
        try {
            identityAdministration.updateOrganizationProfile(actor.tenantId(), userId, blankToNull(employeeNo),
                    blankToNull(phone), blankToNull(email), managerUserId);
            jdbc.update("DELETE FROM department_memberships WHERE tenant_id = ? AND user_id = ?", actor.tenantId(),
                    userId);
            for (UUID departmentId : uniqueDepartmentIds) {
                jdbc.update("""
                        INSERT INTO department_memberships
                            (tenant_id, department_id, user_id, position_id, is_primary)
                        VALUES (?, ?, ?, ?, ?)
                        """, actor.tenantId(), departmentId, userId, positionId,
                        departmentId.equals(primaryDepartmentId));
            }
        } catch (DuplicateKeyException exception) {
            throw conflict("工号已被租户内其他成员使用");
        }
        audit(actor, "MEMBER_ORGANIZATION_UPDATED", "USER", userId, requestId);
        return member(actor, userId);
    }

    public List<Permission> permissions(AuthPrincipal actor) {
        authorizer.requireTenantAdministrator(actor);
        return jdbc.query("SELECT code, name FROM organization_permissions ORDER BY code",
                (rs, row) -> new Permission(rs.getString("code"), rs.getString("name")));
    }

    public List<Role> roles(AuthPrincipal actor) {
        authorizer.requireTenantAdministrator(actor);
        return jdbc.query("""
                SELECT r.id, r.name, r.description,
                       COALESCE(array_agg(p.permission_code ORDER BY p.permission_code)
                           FILTER (WHERE p.permission_code IS NOT NULL), '{}') permissions
                FROM organization_roles r
                LEFT JOIN organization_role_permissions p ON p.role_id = r.id
                WHERE r.tenant_id = ? GROUP BY r.id ORDER BY r.name
                """, (rs, row) -> new Role(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("description"), List.of((String[]) rs.getArray("permissions").getArray())),
                actor.tenantId());
    }

    @Transactional
    public Role createRole(AuthPrincipal actor, String name, String description, Collection<String> permissions,
            String requestId) {
        authorizer.requireTenantAdministrator(actor);
        LinkedHashSet<String> uniquePermissions = new LinkedHashSet<>(permissions);
        validatePermissions(uniquePermissions);
        UUID roleId = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO organization_roles (id, tenant_id, name, description) VALUES (?, ?, ?, ?)",
                    roleId, actor.tenantId(), name, description);
        } catch (DuplicateKeyException exception) {
            throw conflict("角色名称已存在");
        }
        replaceRolePermissions(roleId, uniquePermissions);
        audit(actor, "ORGANIZATION_ROLE_CREATED", "ROLE", roleId, requestId);
        return new Role(roleId, name, description, List.copyOf(uniquePermissions));
    }

    @Transactional
    public Role updateRolePermissions(AuthPrincipal actor, UUID roleId, Collection<String> permissions,
            String requestId) {
        authorizer.requireTenantAdministrator(actor);
        requireRole(actor.tenantId(), roleId);
        LinkedHashSet<String> uniquePermissions = new LinkedHashSet<>(permissions);
        validatePermissions(uniquePermissions);
        replaceRolePermissions(roleId, uniquePermissions);
        audit(actor, "ORGANIZATION_ROLE_PERMISSIONS_UPDATED", "ROLE", roleId, requestId);
        return roles(actor).stream().filter(role -> role.id().equals(roleId)).findFirst().orElseThrow();
    }

    @Transactional
    public Assignment assignRole(AuthPrincipal actor, UUID roleId, UUID userId, String scopeType,
            UUID scopeDepartmentId, String requestId) {
        authorizer.requireTenantAdministrator(actor);
        requireRole(actor.tenantId(), roleId);
        requireUser(actor.tenantId(), userId);
        if (!("TENANT".equals(scopeType) || "DEPARTMENT".equals(scopeType) || "SELF".equals(scopeType))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不支持的数据范围类型");
        }
        if ("DEPARTMENT".equals(scopeType)) {
            requireDepartment(actor.tenantId(), scopeDepartmentId);
        } else if (scopeDepartmentId != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "该数据范围不能指定部门");
        }
        UUID assignmentId = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO organization_role_assignments
                        (id, tenant_id, user_id, role_id, scope_type, scope_department_id)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, assignmentId, actor.tenantId(), userId, roleId, scopeType, scopeDepartmentId);
        } catch (DuplicateKeyException exception) {
            throw conflict("该角色数据范围已分配");
        }
        audit(actor, "ORGANIZATION_ROLE_ASSIGNED", "USER", userId, requestId);
        return new Assignment(assignmentId, roleId, userId, scopeType, scopeDepartmentId);
    }

    public List<Assignment> assignments(AuthPrincipal actor) {
        authorizer.requireTenantAdministrator(actor);
        return jdbc.query("""
                SELECT id, role_id, user_id, scope_type, scope_department_id
                FROM organization_role_assignments WHERE tenant_id = ? ORDER BY created_at, id
                """, (rs, row) -> new Assignment(rs.getObject("id", UUID.class),
                        rs.getObject("role_id", UUID.class), rs.getObject("user_id", UUID.class),
                        rs.getString("scope_type"), rs.getObject("scope_department_id", UUID.class)), actor.tenantId());
    }

    @Transactional
    public void revokeAssignment(AuthPrincipal actor, UUID assignmentId, String requestId) {
        authorizer.requireTenantAdministrator(actor);
        List<UUID> users = jdbc.queryForList("SELECT user_id FROM organization_role_assignments "
                + "WHERE id = ? AND tenant_id = ?", UUID.class, assignmentId, actor.tenantId());
        if (users.isEmpty()) {
            throw notFound("租户内角色授权不存在");
        }
        jdbc.update("DELETE FROM organization_role_assignments WHERE id = ? AND tenant_id = ?", assignmentId,
                actor.tenantId());
        audit(actor, "ORGANIZATION_ROLE_REVOKED", "USER", users.getFirst(), requestId);
    }

    public List<AuditEvent> auditEvents(AuthPrincipal actor, int limit) {
        authorizer.require(actor, "audit.organization.read", null);
        int safeLimit = Math.max(1, Math.min(limit, 200));
        List<AuditEvent> events = auditQuery.organizationEvents(actor.tenantId(), safeLimit).stream()
                .map(event -> new AuditEvent(event.id(), event.actorUserId(), event.eventType(), event.targetType(),
                        event.targetId(), event.requestId(), event.createdAt()))
                .toList();
        auditLog.append(actor, "ORGANIZATION_AUDIT_READ", "AUDIT", "limit=" + safeLimit, null);
        return events;
    }

    private boolean canReadSensitive(AuthPrincipal principal, Member member) {
        return principal.isTenantAdmin()
                || authorizer.can(principal, "org.member.sensitive.read", member.primaryDepartmentId(), member.id())
                || (member.primaryDepartmentId() == null
                    && authorizer.can(principal, "org.member.sensitive.read", null, member.id()));
    }

    private Member member(AuthPrincipal principal, UUID userId) {
        List<Member> members = jdbc.query("""
                SELECT u.id, u.username, u.display_name, u.employee_no, u.phone, u.email, u.status,
                       u.manager_user_id,
                       (SELECT dm.department_id FROM department_memberships dm
                        WHERE dm.user_id = u.id AND dm.tenant_id = u.tenant_id AND dm.is_primary LIMIT 1)
                            primary_department_id
                FROM identity_user_projection u WHERE u.id = ? AND u.tenant_id = ? AND u.status = 'ACTIVE'
                """, (rs, row) -> new Member(rs.getObject("id", UUID.class), rs.getString("username"),
                        rs.getString("display_name"), rs.getString("employee_no"), rs.getString("phone"),
                        rs.getString("email"), rs.getString("status"), rs.getObject("manager_user_id", UUID.class),
                        rs.getObject("primary_department_id", UUID.class)), userId, principal.tenantId());
        if (members.isEmpty()) {
            throw notFound("租户内成员不存在");
        }
        Member member = members.getFirst();
        return canReadSensitive(principal, member) ? member : member.withoutSensitiveFields();
    }

    private void replaceRolePermissions(UUID roleId, Collection<String> permissions) {
        jdbc.update("DELETE FROM organization_role_permissions WHERE role_id = ?", roleId);
        permissions.forEach(permission -> jdbc.update("INSERT INTO organization_role_permissions "
                + "(role_id, permission_code) VALUES (?, ?)", roleId, permission));
    }

    private void validatePermissions(Collection<String> permissions) {
        List<String> knownPermissions = jdbc.queryForList("SELECT code FROM organization_permissions", String.class);
        if (!knownPermissions.containsAll(new HashSet<>(permissions))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "包含不存在的权限代码");
        }
    }

    private void requireDepartment(UUID tenantId, UUID departmentId) {
        if (departmentId == null) {
            throw notFound("租户内部门不存在");
        }
        requireExists("SELECT COUNT(*) FROM departments WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'",
                "租户内部门不存在", departmentId, tenantId);
    }

    private void requirePosition(UUID tenantId, UUID positionId) {
        requireExists("SELECT COUNT(*) FROM positions WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'",
                "租户内岗位不存在", positionId, tenantId);
    }

    private void requireUser(UUID tenantId, UUID userId) {
        requireExists("SELECT COUNT(*) FROM identity_user_projection WHERE id = ? AND tenant_id = ? AND status <> 'LEFT'",
                "租户内成员不存在", userId, tenantId);
    }

    private void requireRole(UUID tenantId, UUID roleId) {
        requireExists("SELECT COUNT(*) FROM organization_roles WHERE id = ? AND tenant_id = ?",
                "租户内角色不存在", roleId, tenantId);
    }

    private void requireExists(String sql, String message, Object... arguments) {
        Integer count = jdbc.queryForObject(sql, Integer.class, arguments);
        if (count == null || count == 0) {
            throw notFound(message);
        }
    }

    private boolean isDescendant(UUID tenantId, UUID departmentId, UUID candidateParentId) {
        if (candidateParentId == null) {
            return false;
        }
        Integer count = jdbc.queryForObject("""
                WITH RECURSIVE subtree AS (
                    SELECT id FROM departments WHERE parent_id = ? AND tenant_id = ? AND status = 'ACTIVE'
                    UNION ALL
                    SELECT d.id FROM departments d JOIN subtree s ON d.parent_id = s.id
                    WHERE d.tenant_id = ? AND d.status = 'ACTIVE'
                ) SELECT COUNT(*) FROM subtree WHERE id = ?
                """, Integer.class, departmentId, tenantId, tenantId, candidateParentId);
        return count != null && count > 0;
    }

    private void audit(AuthPrincipal actor, String eventType, String targetType, UUID targetId, String requestId) {
        auditLog.append(actor, eventType, targetType, targetId, requestId);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    
    
    
    
    
    
    
}
