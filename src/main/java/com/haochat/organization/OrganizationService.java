package com.haochat.organization;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.api.IdentityAdministration;
import com.haochat.organization.OrganizationAuthorizer;
import com.haochat.shared.audit.AuditLogPort;
import com.haochat.shared.audit.AuditQueryPort;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Stable application port; database implementation lives in the module infrastructure package. */
public abstract class OrganizationService {
    public abstract List<Department> departments(AuthPrincipal principal);

    public abstract Department createDepartment(AuthPrincipal actor, UUID parentId, String name, int sortOrder,
                String requestId);

    public abstract Department updateDepartment(AuthPrincipal actor, UUID departmentId, UUID parentId, String name,
                int sortOrder, String requestId);

    public abstract void archiveDepartment(AuthPrincipal actor, UUID departmentId, String requestId);

    public abstract List<Position> positions(AuthPrincipal principal);

    public abstract Position createPosition(AuthPrincipal actor, String name, String description, String requestId);

    public abstract List<Member> directory(AuthPrincipal principal, String keyword, UUID departmentId);

    public abstract Member updateMemberOrganization(AuthPrincipal actor, UUID userId, String employeeNo, String phone,
                String email, UUID managerUserId, Collection<UUID> departmentIds, UUID primaryDepartmentId,
                UUID positionId, String requestId);

    public abstract List<Permission> permissions(AuthPrincipal actor);

    public abstract List<Role> roles(AuthPrincipal actor);

    public abstract Role createRole(AuthPrincipal actor, String name, String description, Collection<String> permissions,
                String requestId);

    public abstract Role updateRolePermissions(AuthPrincipal actor, UUID roleId, Collection<String> permissions,
                String requestId);

    public abstract Assignment assignRole(AuthPrincipal actor, UUID roleId, UUID userId, String scopeType,
                UUID scopeDepartmentId, String requestId);

    public abstract List<Assignment> assignments(AuthPrincipal actor);

    public abstract void revokeAssignment(AuthPrincipal actor, UUID assignmentId, String requestId);

    public abstract List<AuditEvent> auditEvents(AuthPrincipal actor, int limit);

    public record Department(UUID id, UUID parentId, String name, int sortOrder, String status) { }

    public record Position(UUID id, String name, String description, String status) { }

    public record Permission(String code, String name) { }

    public record Role(UUID id, String name, String description, List<String> permissions) { }

    public record Assignment(UUID id, UUID roleId, UUID userId, String scopeType, UUID scopeDepartmentId) { }

    public record AuditEvent(UUID id, UUID actorUserId, String eventType, String targetType, String targetId,
                String requestId, Instant createdAt) { }

    public record Member(UUID id, String username, String displayName, String employeeNo, String phone, String email,
                String status, UUID managerUserId, UUID primaryDepartmentId) {
        public Member withoutSensitiveFields() {
                return new Member(id, username, displayName, employeeNo, null, null, status, managerUserId,
                        primaryDepartmentId);
            }
        }
}
