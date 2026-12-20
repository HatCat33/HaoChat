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
import org.springframework.jdbc.core.ConnectionCallback;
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
        jdbc.update("UPDATE departments SET status = 'ARCHIVED', updated_at = CURRENT_TIMESTAMP "
                + "WHERE tenant_id = ? AND id = ?", actor.tenantId(), departmentId);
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
                       u.manager_user_id, u.member_type, u.external_organization,
                       COALESCE(cp.favorite, FALSE) favorite, COALESCE(cp.blocked, FALSE) blocked,
                       (SELECT dm.department_id FROM department_memberships dm
                        WHERE dm.user_id = u.id AND dm.tenant_id = u.tenant_id AND dm.is_primary LIMIT 1) primary_department_id
                FROM identity_user_projection u LEFT JOIN department_memberships m ON m.user_id = u.id AND m.tenant_id = u.tenant_id
                LEFT JOIN contact_preferences cp ON cp.tenant_id = u.tenant_id
                    AND cp.owner_user_id = ? AND cp.contact_user_id = u.id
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
                        rs.getObject("primary_department_id", UUID.class), MemberType.valueOf(rs.getString("member_type")),
                        rs.getString("external_organization"), rs.getBoolean("favorite"), rs.getBoolean("blocked")),
                principal.userId(), principal.tenantId(), departmentId,
                departmentId, search, search, search, search, searchSensitive, search, search);
        return members.stream().map(member -> member.memberType() == MemberType.INTERNAL
                ? (canReadSensitive(principal, member) ? member : member.withoutSensitiveFields())
                : member.externalProjection()).toList();
    }

    @Transactional
    public Member updateMemberClassification(AuthPrincipal actor, UUID userId, MemberType memberType,
            String externalOrganization, String requestId) {
        authorizer.requireTenantAdministrator(actor);
        requireUser(actor.tenantId(), userId);
        String organization = blankToNull(externalOrganization);
        if (memberType == MemberType.INTERNAL && organization != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "内部成员不能设置外部组织");
        }
        identityAdministration.updateMemberClassification(actor.tenantId(), userId, memberType.name(), organization);
        if (memberType == MemberType.INTERNAL) {
            jdbc.update("""
                    UPDATE contact_preferences SET blocked = FALSE, updated_at = CURRENT_TIMESTAMP
                    WHERE tenant_id = ? AND blocked = TRUE
                      AND (owner_user_id = ? OR contact_user_id = ?)
                    """, actor.tenantId(), userId, userId);
        }
        audit(actor, "MEMBER_CLASSIFICATION_CHANGED", "USER", userId, requestId);
        return member(actor, userId);
    }

    @Transactional
    public Member updateContactPreference(AuthPrincipal actor, UUID userId, boolean favorite, boolean blocked,
            String requestId) {
        if (actor.userId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不能对自己设置联系人偏好");
        }
        Member target = rawMember(actor, userId);
        if (target.memberType() == MemberType.INTERNAL && blocked) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "企业内部关系由企业策略决定，不能个人拉黑");
        }
        if (target.memberType() == MemberType.INTERNAL && target.blocked()) {
            jdbc.update("""
                    UPDATE contact_preferences SET blocked = FALSE, updated_at = CURRENT_TIMESTAMP
                    WHERE tenant_id = ? AND owner_user_id = ? AND contact_user_id = ?
                    """, actor.tenantId(), actor.userId(), userId);
        }
        jdbc.update("""
                INSERT INTO contact_preferences
                    (tenant_id, owner_user_id, contact_user_id, favorite, blocked, updated_at)
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (tenant_id, owner_user_id, contact_user_id)
                DO UPDATE SET favorite = EXCLUDED.favorite, blocked = EXCLUDED.blocked,
                              updated_at = CURRENT_TIMESTAMP
                """, actor.tenantId(), actor.userId(), userId, favorite, blocked);
        audit(actor, blocked ? "EXTERNAL_CONTACT_BLOCKED" : "CONTACT_PREFERENCE_CHANGED", "USER", userId, requestId);
        return member(actor, userId);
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
        replaceRolePermissions(actor.tenantId(), roleId, uniquePermissions);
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
        replaceRolePermissions(actor.tenantId(), roleId, uniquePermissions);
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

    public List<BusinessSpace> businessSpaces(AuthPrincipal actor) {
        return jdbc.query("""
                SELECT s.id, s.name, s.description, s.visibility, s.visibility_department_id, s.join_rule, s.status,
                       m.role member_role,
                       CASE WHEN m.user_id IS NOT NULL THEN 'MEMBER'
                            WHEN EXISTS (SELECT 1 FROM business_space_join_requests r
                                 WHERE r.tenant_id = s.tenant_id AND r.space_id = s.id
                                   AND r.requester_user_id = ? AND r.status = 'PENDING') THEN 'PENDING'
                            ELSE 'NONE' END membership_status
                FROM business_spaces s
                LEFT JOIN business_space_members m ON m.tenant_id = s.tenant_id AND m.space_id = s.id
                    AND m.user_id = ? AND m.status = 'ACTIVE'
                WHERE s.tenant_id = ? AND (
                    s.visibility = 'TENANT' OR m.user_id IS NOT NULL
                    OR (s.visibility = 'DEPARTMENT' AND EXISTS (
                        SELECT 1 FROM department_memberships dm WHERE dm.tenant_id = s.tenant_id
                          AND dm.department_id = s.visibility_department_id AND dm.user_id = ?)))
                ORDER BY s.status, s.name, s.id
                """, (rs, row) -> businessSpace(actor, rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("description"), rs.getString("visibility"),
                        rs.getObject("visibility_department_id", UUID.class), rs.getString("join_rule"),
                        rs.getString("status"), rs.getString("membership_status"), rs.getString("member_role")),
                actor.userId(), actor.userId(), actor.tenantId(), actor.userId());
    }

    @Transactional
    public BusinessSpace createBusinessSpace(AuthPrincipal actor, String name, String description, String visibility,
            UUID visibilityDepartmentId, String joinRule, Collection<UUID> administratorUserIds, String requestId) {
        authorizer.requireTenantAdministrator(actor);
        if ("DEPARTMENT".equals(visibility)) requireDepartment(actor.tenantId(), visibilityDepartmentId);
        else if (visibilityDepartmentId != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "该可见范围不能指定部门");
        LinkedHashSet<UUID> administrators = new LinkedHashSet<>(administratorUserIds);
        administrators.add(actor.userId());
        administrators.forEach(id -> requireUser(actor.tenantId(), id));
        UUID spaceId = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO business_spaces
                        (id, tenant_id, name, description, visibility, visibility_department_id, join_rule, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, spaceId, actor.tenantId(), name.trim(), blankToNull(description) == null ? "" : description.trim(),
                    visibility, visibilityDepartmentId, joinRule, actor.userId());
        } catch (DuplicateKeyException exception) { throw conflict("业务空间名称已存在"); }
        administrators.forEach(id -> jdbc.update("""
                INSERT INTO business_space_members (tenant_id, space_id, user_id, role, joined_by)
                VALUES (?, ?, ?, 'ADMIN', ?)
                """, actor.tenantId(), spaceId, id, actor.userId()));
        audit(actor, "BUSINESS_SPACE_CREATED", "BUSINESS_SPACE", spaceId, requestId);
        return findVisibleBusinessSpace(actor, spaceId);
    }

    @Transactional
    public BusinessSpace addBusinessSpaceRegion(AuthPrincipal actor, UUID spaceId, String name, int sortOrder,
            String requestId) {
        requireBusinessSpaceManager(actor, spaceId);
        try {
            jdbc.update("INSERT INTO business_space_regions (id, tenant_id, space_id, name, sort_order) "
                    + "VALUES (?, ?, ?, ?, ?)", UUID.randomUUID(), actor.tenantId(), spaceId, name.trim(), sortOrder);
        } catch (DuplicateKeyException exception) { throw conflict("空间内区域名称已存在"); }
        audit(actor, "BUSINESS_SPACE_REGION_CREATED", "BUSINESS_SPACE", spaceId, requestId);
        return findVisibleBusinessSpace(actor, spaceId);
    }

    @Transactional
    public BusinessSpace updateBusinessSpace(AuthPrincipal actor, UUID spaceId, String name, String description,
            String visibility, UUID visibilityDepartmentId, String joinRule, String status,
            Collection<UUID> administratorUserIds, String requestId) {
        authorizer.requireTenantAdministrator(actor);
        requireBusinessSpace(actor.tenantId(), spaceId);
        if ("DEPARTMENT".equals(visibility)) requireDepartment(actor.tenantId(), visibilityDepartmentId);
        else if (visibilityDepartmentId != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "该可见范围不能指定部门");
        LinkedHashSet<UUID> administrators = new LinkedHashSet<>(administratorUserIds);
        administrators.add(actor.userId());
        administrators.forEach(id -> requireUser(actor.tenantId(), id));
        try {
            jdbc.update("""
                    UPDATE business_spaces SET name = ?, description = ?, visibility = ?,
                        visibility_department_id = ?, join_rule = ?, status = ?, updated_at = CURRENT_TIMESTAMP
                    WHERE id = ? AND tenant_id = ?
                    """, name.trim(), blankToNull(description) == null ? "" : description.trim(), visibility,
                    visibilityDepartmentId, joinRule, status, spaceId, actor.tenantId());
        } catch (DuplicateKeyException exception) { throw conflict("业务空间名称已存在"); }
        jdbc.update("""
                UPDATE business_space_members SET role = 'MEMBER', updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND space_id = ? AND role = 'ADMIN'
                  AND NOT (user_id = ANY (?::uuid[]))
                """, actor.tenantId(), spaceId, uuidArray(administrators));
        administrators.forEach(id -> jdbc.update("""
                INSERT INTO business_space_members (tenant_id, space_id, user_id, role, status, joined_by)
                VALUES (?, ?, ?, 'ADMIN', 'ACTIVE', ?)
                ON CONFLICT (tenant_id, space_id, user_id) DO UPDATE SET role = 'ADMIN', status = 'ACTIVE',
                    left_at = NULL, joined_by = EXCLUDED.joined_by, updated_at = CURRENT_TIMESTAMP
                """, actor.tenantId(), spaceId, id, actor.userId()));
        audit(actor, "BUSINESS_SPACE_UPDATED", "BUSINESS_SPACE", spaceId, requestId);
        return findVisibleBusinessSpace(actor, spaceId);
    }

    @Transactional
    public BusinessSpace applyToBusinessSpace(AuthPrincipal actor, UUID spaceId, String reason, String requestId) {
        BusinessSpace space = findVisibleBusinessSpace(actor, spaceId);
        if (!"ACTIVE".equals(space.status())) throw conflict("业务空间已停用");
        if ("MEMBER".equals(space.membershipStatus())) return space;
        if ("INVITE_ONLY".equals(space.joinRule())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "该业务空间仅允许邀请加入");
        }
        if ("OPEN".equals(space.joinRule())) {
            jdbc.update("""
                    INSERT INTO business_space_members (tenant_id, space_id, user_id, role, status, joined_by)
                    VALUES (?, ?, ?, 'MEMBER', 'ACTIVE', ?)
                    ON CONFLICT (tenant_id, space_id, user_id) DO UPDATE SET status = 'ACTIVE', left_at = NULL,
                        joined_by = EXCLUDED.joined_by, updated_at = CURRENT_TIMESTAMP
                    """, actor.tenantId(), spaceId, actor.userId(), actor.userId());
            audit(actor, "BUSINESS_SPACE_JOINED", "BUSINESS_SPACE", spaceId, requestId);
        } else {
            jdbc.update("""
                    INSERT INTO business_space_join_requests
                        (id, tenant_id, space_id, requester_user_id, reason)
                    VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT (tenant_id, space_id, requester_user_id)
                        WHERE status = 'PENDING'
                    DO NOTHING
                    """, UUID.randomUUID(), actor.tenantId(), spaceId, actor.userId(), blankToNull(reason));
            audit(actor, "BUSINESS_SPACE_JOIN_REQUESTED", "BUSINESS_SPACE", spaceId, requestId);
        }
        return findVisibleBusinessSpace(actor, spaceId);
    }

    @Transactional
    public BusinessSpace decideBusinessSpaceRequest(AuthPrincipal actor, UUID spaceId, UUID requestIdValue,
            boolean approve, String requestId) {
        requireBusinessSpaceManager(actor, spaceId);
        List<UUID> requesters = jdbc.queryForList("""
                SELECT requester_user_id FROM business_space_join_requests
                WHERE id = ? AND tenant_id = ? AND space_id = ? AND status = 'PENDING' FOR UPDATE
                """, UUID.class, requestIdValue, actor.tenantId(), spaceId);
        if (requesters.isEmpty()) throw notFound("待处理加入申请不存在");
        UUID requester = requesters.getFirst();
        if (approve) jdbc.update("""
                INSERT INTO business_space_members (tenant_id, space_id, user_id, role, status, joined_by)
                VALUES (?, ?, ?, 'MEMBER', 'ACTIVE', ?) ON CONFLICT (tenant_id, space_id, user_id) DO UPDATE
                SET status = 'ACTIVE', left_at = NULL, joined_by = EXCLUDED.joined_by,
                    updated_at = CURRENT_TIMESTAMP
                """, actor.tenantId(), spaceId, requester, actor.userId());
        jdbc.update("""
                UPDATE business_space_join_requests SET status = ?, handled_by = ?, handled_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP WHERE id = ? AND tenant_id = ? AND space_id = ?
                """, approve ? "APPROVED" : "REJECTED", actor.userId(), requestIdValue, actor.tenantId(), spaceId);
        audit(actor, approve ? "BUSINESS_SPACE_JOIN_APPROVED" : "BUSINESS_SPACE_JOIN_REJECTED",
                "BUSINESS_SPACE", spaceId, requestId);
        return findVisibleBusinessSpace(actor, spaceId);
    }

    @Transactional
    public BusinessSpace cancelBusinessSpaceRequest(AuthPrincipal actor, UUID spaceId, String requestId) {
        BusinessSpace space = findVisibleBusinessSpace(actor, spaceId);
        int updated = jdbc.update("""
                UPDATE business_space_join_requests SET status = 'CANCELLED', handled_by = ?,
                    handled_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND space_id = ? AND requester_user_id = ? AND status = 'PENDING'
                """, actor.userId(), actor.tenantId(), spaceId, actor.userId());
        if (updated == 0 && !"PENDING".equals(space.membershipStatus())) return space;
        audit(actor, "BUSINESS_SPACE_JOIN_CANCELLED", "BUSINESS_SPACE", spaceId, requestId);
        return findVisibleBusinessSpace(actor, spaceId);
    }

    @Transactional
    public BusinessSpace inviteBusinessSpaceMembers(AuthPrincipal actor, UUID spaceId, Collection<UUID> userIds,
            String requestId) {
        requireBusinessSpaceManager(actor, spaceId);
        requireActiveBusinessSpace(actor.tenantId(), spaceId);
        LinkedHashSet<UUID> uniqueUserIds = new LinkedHashSet<>(userIds);
        uniqueUserIds.forEach(id -> requireUser(actor.tenantId(), id));
        uniqueUserIds.forEach(id -> jdbc.update("""
                INSERT INTO business_space_members (tenant_id, space_id, user_id, role, status, joined_by)
                VALUES (?, ?, ?, 'MEMBER', 'ACTIVE', ?)
                ON CONFLICT (tenant_id, space_id, user_id) DO UPDATE SET status = 'ACTIVE', left_at = NULL,
                    joined_by = EXCLUDED.joined_by, updated_at = CURRENT_TIMESTAMP
                """, actor.tenantId(), spaceId, id, actor.userId()));
        jdbc.update("""
                UPDATE business_space_join_requests SET status = 'APPROVED', handled_by = ?,
                    handled_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND space_id = ? AND requester_user_id = ANY (?::uuid[]) AND status = 'PENDING'
                """, actor.userId(), actor.tenantId(), spaceId, uuidArray(uniqueUserIds));
        audit(actor, "BUSINESS_SPACE_MEMBERS_INVITED", "BUSINESS_SPACE", spaceId, requestId);
        return findVisibleBusinessSpace(actor, spaceId);
    }

    @Transactional
    public BusinessSpace leaveBusinessSpace(AuthPrincipal actor, UUID spaceId, String requestId) {
        BusinessSpace space = findVisibleBusinessSpace(actor, spaceId);
        if (!"MEMBER".equals(space.membershipStatus())) return space;
        if ("ADMIN".equals(space.memberRole())) {
            Integer administrators = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM business_space_members
                    WHERE tenant_id = ? AND space_id = ? AND role = 'ADMIN' AND status = 'ACTIVE'
                    """, Integer.class, actor.tenantId(), spaceId);
            if (administrators != null && administrators <= 1) throw conflict("业务空间至少保留一名管理员");
        }
        jdbc.update("""
                UPDATE business_space_members SET status = 'LEFT', left_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP WHERE tenant_id = ? AND space_id = ? AND user_id = ?
                """, actor.tenantId(), spaceId, actor.userId());
        audit(actor, "BUSINESS_SPACE_LEFT", "BUSINESS_SPACE", spaceId, requestId);
        return businessSpaceById(actor, spaceId);
    }

    @Override
    public List<UUID> businessSpaceMemberUserIds(AuthPrincipal actor, UUID spaceId) {
        BusinessSpace space = businessSpaceById(actor, spaceId);
        if (!"ACTIVE".equals(space.status())) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                "业务空间不存在或不可用");
        return jdbc.queryForList("SELECT user_id FROM business_space_members WHERE tenant_id=? AND space_id=? "
                + "AND status='ACTIVE' ORDER BY joined_at,user_id", UUID.class, actor.tenantId(), spaceId);
    }

    private BusinessSpace findVisibleBusinessSpace(AuthPrincipal actor, UUID spaceId) {
        return businessSpaces(actor).stream().filter(space -> space.id().equals(spaceId)).findFirst()
                .orElseThrow(() -> notFound("租户内可见业务空间不存在"));
    }

    private BusinessSpace businessSpace(AuthPrincipal actor, UUID id, String name, String description,
            String visibility, UUID visibilityDepartmentId, String joinRule, String status,
            String membershipStatus, String memberRole) {
        List<BusinessSpaceRegion> regions = jdbc.query("""
                SELECT id, name, sort_order FROM business_space_regions
                WHERE tenant_id = ? AND space_id = ? ORDER BY sort_order, name, id
                """, (rs, row) -> new BusinessSpaceRegion(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getInt("sort_order")), actor.tenantId(), id);
        boolean manager = actor.isTenantAdmin() || "ADMIN".equals(memberRole);
        List<BusinessSpaceJoinRequest> requests = manager ? jdbc.query("""
                SELECT r.id, r.requester_user_id, u.display_name, r.status, r.reason, r.created_at
                FROM business_space_join_requests r JOIN identity_user_projection u
                  ON u.tenant_id = r.tenant_id AND u.id = r.requester_user_id
                WHERE r.tenant_id = ? AND r.space_id = ? AND r.status = 'PENDING'
                ORDER BY r.created_at, r.id
                """, (rs, row) -> new BusinessSpaceJoinRequest(rs.getObject("id", UUID.class),
                        rs.getObject("requester_user_id", UUID.class), rs.getString("display_name"),
                        rs.getString("status"), rs.getString("reason"), rs.getTimestamp("created_at").toInstant()),
                actor.tenantId(), id) : List.of();
        return new BusinessSpace(id, name, description, visibility, visibilityDepartmentId, joinRule, status,
                membershipStatus, memberRole, regions, requests);
    }

    private void requireBusinessSpaceManager(AuthPrincipal actor, UUID spaceId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM business_spaces s LEFT JOIN business_space_members m
                  ON m.tenant_id = s.tenant_id AND m.space_id = s.id AND m.user_id = ? AND m.role = 'ADMIN'
                    AND m.status = 'ACTIVE'
                WHERE s.id = ? AND s.tenant_id = ? AND (? OR m.user_id IS NOT NULL)
                """, Integer.class, actor.userId(), spaceId, actor.tenantId(), actor.isTenantAdmin());
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "需要业务空间管理员权限");
    }

    private BusinessSpace businessSpaceById(AuthPrincipal actor, UUID spaceId) {
        return jdbc.query("""
                SELECT s.id, s.name, s.description, s.visibility, s.visibility_department_id, s.join_rule, s.status,
                       m.role member_role,
                       CASE WHEN m.user_id IS NOT NULL THEN 'MEMBER'
                            WHEN EXISTS (SELECT 1 FROM business_space_join_requests r
                                 WHERE r.tenant_id = s.tenant_id AND r.space_id = s.id
                                   AND r.requester_user_id = ? AND r.status = 'PENDING') THEN 'PENDING'
                            ELSE 'NONE' END membership_status
                FROM business_spaces s LEFT JOIN business_space_members m
                  ON m.tenant_id = s.tenant_id AND m.space_id = s.id AND m.user_id = ? AND m.status = 'ACTIVE'
                WHERE s.tenant_id = ? AND s.id = ?
                """, (rs, row) -> businessSpace(actor, rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("description"), rs.getString("visibility"),
                        rs.getObject("visibility_department_id", UUID.class), rs.getString("join_rule"),
                        rs.getString("status"), rs.getString("membership_status"), rs.getString("member_role")),
                actor.userId(), actor.userId(), actor.tenantId(), spaceId).stream().findFirst()
                .orElseThrow(() -> notFound("租户内业务空间不存在"));
    }

    private void requireBusinessSpace(UUID tenantId, UUID spaceId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM business_spaces WHERE tenant_id = ? AND id = ?",
                Integer.class, tenantId, spaceId);
        if (count == null || count == 0) throw notFound("租户内业务空间不存在");
    }

    private void requireActiveBusinessSpace(UUID tenantId, UUID spaceId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM business_spaces WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE'
                """, Integer.class, tenantId, spaceId);
        if (count == null || count == 0) throw conflict("业务空间已停用");
    }

    private java.sql.Array uuidArray(Collection<UUID> values) {
        return jdbc.execute((ConnectionCallback<java.sql.Array>) connection ->
                connection.createArrayOf("uuid", values.toArray(UUID[]::new)));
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
                       u.manager_user_id, u.member_type, u.external_organization,
                       COALESCE(cp.favorite, FALSE) favorite, COALESCE(cp.blocked, FALSE) blocked,
                       (SELECT dm.department_id FROM department_memberships dm
                        WHERE dm.user_id = u.id AND dm.tenant_id = u.tenant_id AND dm.is_primary LIMIT 1)
                            primary_department_id
                FROM identity_user_projection u
                LEFT JOIN contact_preferences cp ON cp.tenant_id = u.tenant_id
                    AND cp.owner_user_id = ? AND cp.contact_user_id = u.id
                WHERE u.id = ? AND u.tenant_id = ? AND u.status = 'ACTIVE'
                """, (rs, row) -> new Member(rs.getObject("id", UUID.class), rs.getString("username"),
                        rs.getString("display_name"), rs.getString("employee_no"), rs.getString("phone"),
                        rs.getString("email"), rs.getString("status"), rs.getObject("manager_user_id", UUID.class),
                        rs.getObject("primary_department_id", UUID.class), MemberType.valueOf(rs.getString("member_type")),
                        rs.getString("external_organization"), rs.getBoolean("favorite"), rs.getBoolean("blocked")),
                principal.userId(), userId, principal.tenantId());
        if (members.isEmpty()) {
            throw notFound("租户内成员不存在");
        }
        Member member = members.getFirst();
        if (member.memberType() != MemberType.INTERNAL) return member.externalProjection();
        return canReadSensitive(principal, member) ? member : member.withoutSensitiveFields();
    }

    private Member rawMember(AuthPrincipal principal, UUID userId) {
        return jdbc.query("""
                SELECT u.id, u.username, u.display_name, u.employee_no, u.phone, u.email, u.status,
                       u.manager_user_id, u.member_type, u.external_organization,
                       NULL::uuid primary_department_id, COALESCE(cp.favorite, FALSE) favorite,
                       COALESCE(cp.blocked, FALSE) blocked
                FROM identity_user_projection u
                LEFT JOIN contact_preferences cp ON cp.tenant_id = u.tenant_id
                    AND cp.owner_user_id = ? AND cp.contact_user_id = u.id
                WHERE u.id = ? AND u.tenant_id = ? AND u.status = 'ACTIVE'
                """, (rs, row) -> new Member(rs.getObject("id", UUID.class), rs.getString("username"),
                        rs.getString("display_name"), rs.getString("employee_no"), rs.getString("phone"),
                        rs.getString("email"), rs.getString("status"), rs.getObject("manager_user_id", UUID.class),
                        null, MemberType.valueOf(rs.getString("member_type")), rs.getString("external_organization"),
                        rs.getBoolean("favorite"), rs.getBoolean("blocked")), principal.userId(), userId,
                principal.tenantId()).stream().findFirst().orElseThrow(() -> notFound("租户内成员不存在"));
    }

    private void replaceRolePermissions(UUID tenantId, UUID roleId, Collection<String> permissions) {
        jdbc.update("DELETE FROM organization_role_permissions WHERE role_id IN "
                + "(SELECT id FROM organization_roles WHERE id = ? AND tenant_id = ?)", roleId, tenantId);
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
