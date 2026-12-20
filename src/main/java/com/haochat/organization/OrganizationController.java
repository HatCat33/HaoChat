package com.haochat.organization;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organization")
public class OrganizationController {

    private final OrganizationService organizationService;

    public OrganizationController(OrganizationService organizationService) {
        this.organizationService = organizationService;
    }

    @GetMapping("/departments")
    List<OrganizationService.Department> departments(HttpServletRequest request) {
        return organizationService.departments(principal(request));
    }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    OrganizationService.Department createDepartment(@Valid @RequestBody DepartmentRequest body,
            HttpServletRequest request) {
        return organizationService.createDepartment(principal(request), body.parentId(), body.name(), body.sortOrder(),
                requestId(request));
    }

    @PutMapping("/departments/{departmentId}")
    OrganizationService.Department updateDepartment(@PathVariable UUID departmentId,
            @Valid @RequestBody DepartmentRequest body, HttpServletRequest request) {
        return organizationService.updateDepartment(principal(request), departmentId, body.parentId(), body.name(),
                body.sortOrder(), requestId(request));
    }

    @DeleteMapping("/departments/{departmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void archiveDepartment(@PathVariable UUID departmentId, HttpServletRequest request) {
        organizationService.archiveDepartment(principal(request), departmentId, requestId(request));
    }

    @GetMapping("/positions")
    List<OrganizationService.Position> positions(HttpServletRequest request) {
        return organizationService.positions(principal(request));
    }

    @PostMapping("/positions")
    @ResponseStatus(HttpStatus.CREATED)
    OrganizationService.Position createPosition(@Valid @RequestBody PositionRequest body,
            HttpServletRequest request) {
        return organizationService.createPosition(principal(request), body.name(), body.description(),
                requestId(request));
    }

    @GetMapping("/directory")
    List<OrganizationService.Member> directory(
            @RequestParam(required = false) @Size(max = 120) String keyword,
            @RequestParam(required = false) UUID departmentId,
            HttpServletRequest request) {
        return organizationService.directory(principal(request), keyword, departmentId);
    }

    @PatchMapping("/members/{userId}")
    OrganizationService.Member updateMember(@PathVariable UUID userId,
            @Valid @RequestBody MemberOrganizationRequest body, HttpServletRequest request) {
        return organizationService.updateMemberOrganization(principal(request), userId, body.employeeNo(),
                body.phone(), body.email(), body.managerUserId(), body.departmentIds(), body.primaryDepartmentId(),
                body.positionId(), requestId(request));
    }

    @PutMapping("/members/{userId}/classification")
    OrganizationService.Member updateMemberClassification(@PathVariable UUID userId,
            @Valid @RequestBody MemberClassificationRequest body, HttpServletRequest request) {
        return organizationService.updateMemberClassification(principal(request), userId, body.memberType(),
                body.externalOrganization(), requestId(request));
    }

    @PutMapping("/contacts/{userId}/preference")
    OrganizationService.Member updateContactPreference(@PathVariable UUID userId,
            @Valid @RequestBody ContactPreferenceRequest body, HttpServletRequest request) {
        return organizationService.updateContactPreference(principal(request), userId, body.favorite(), body.blocked(),
                requestId(request));
    }

    @GetMapping("/permissions")
    List<OrganizationService.Permission> permissions(HttpServletRequest request) {
        return organizationService.permissions(principal(request));
    }

    @GetMapping("/roles")
    List<OrganizationService.Role> roles(HttpServletRequest request) {
        return organizationService.roles(principal(request));
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    OrganizationService.Role createRole(@Valid @RequestBody RoleRequest body, HttpServletRequest request) {
        return organizationService.createRole(principal(request), body.name(), body.description(), body.permissions(),
                requestId(request));
    }

    @PutMapping("/roles/{roleId}/permissions")
    OrganizationService.Role updateRolePermissions(@PathVariable UUID roleId,
            @Valid @RequestBody RolePermissionsRequest body, HttpServletRequest request) {
        return organizationService.updateRolePermissions(principal(request), roleId, body.permissions(),
                requestId(request));
    }

    @PostMapping("/role-assignments")
    @ResponseStatus(HttpStatus.CREATED)
    OrganizationService.Assignment assignRole(@Valid @RequestBody RoleAssignmentRequest body,
            HttpServletRequest request) {
        return organizationService.assignRole(principal(request), body.roleId(), body.userId(), body.scopeType(),
                body.scopeDepartmentId(), requestId(request));
    }

    @GetMapping("/role-assignments")
    List<OrganizationService.Assignment> assignments(HttpServletRequest request) {
        return organizationService.assignments(principal(request));
    }

    @DeleteMapping("/role-assignments/{assignmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeAssignment(@PathVariable UUID assignmentId, HttpServletRequest request) {
        organizationService.revokeAssignment(principal(request), assignmentId, requestId(request));
    }

    @GetMapping("/audit-events")
    List<OrganizationService.AuditEvent> auditEvents(
            @RequestParam(defaultValue = "100") int limit, HttpServletRequest request) {
        return organizationService.auditEvents(principal(request), limit);
    }

    @GetMapping("/business-spaces")
    List<OrganizationService.BusinessSpace> businessSpaces(HttpServletRequest request) {
        return organizationService.businessSpaces(principal(request));
    }

    @PostMapping("/business-spaces")
    @ResponseStatus(HttpStatus.CREATED)
    OrganizationService.BusinessSpace createBusinessSpace(@Valid @RequestBody BusinessSpaceRequest body,
            HttpServletRequest request) {
        return organizationService.createBusinessSpace(principal(request), body.name(), body.description(),
                body.visibility(), body.visibilityDepartmentId(), body.joinRule(), body.administratorUserIds(),
                requestId(request));
    }

    @PutMapping("/business-spaces/{spaceId}")
    OrganizationService.BusinessSpace updateBusinessSpace(@PathVariable UUID spaceId,
            @Valid @RequestBody BusinessSpaceUpdateRequest body, HttpServletRequest request) {
        return organizationService.updateBusinessSpace(principal(request), spaceId, body.name(), body.description(),
                body.visibility(), body.visibilityDepartmentId(), body.joinRule(), body.status(),
                body.administratorUserIds(), requestId(request));
    }

    @PostMapping("/business-spaces/{spaceId}/regions")
    @ResponseStatus(HttpStatus.CREATED)
    OrganizationService.BusinessSpace addBusinessSpaceRegion(@PathVariable UUID spaceId,
            @Valid @RequestBody BusinessSpaceRegionRequest body, HttpServletRequest request) {
        return organizationService.addBusinessSpaceRegion(principal(request), spaceId, body.name(), body.sortOrder(),
                requestId(request));
    }

    @PostMapping("/business-spaces/{spaceId}/join-requests")
    OrganizationService.BusinessSpace applyToBusinessSpace(@PathVariable UUID spaceId,
            @Valid @RequestBody BusinessSpaceJoinRequest body, HttpServletRequest request) {
        return organizationService.applyToBusinessSpace(principal(request), spaceId, body.reason(), requestId(request));
    }

    @PostMapping("/business-spaces/{spaceId}/join-requests/{joinRequestId}/decision")
    OrganizationService.BusinessSpace decideBusinessSpaceRequest(@PathVariable UUID spaceId,
            @PathVariable UUID joinRequestId, @Valid @RequestBody BusinessSpaceDecisionRequest body,
            HttpServletRequest request) {
        return organizationService.decideBusinessSpaceRequest(principal(request), spaceId, joinRequestId,
                body.approve(), requestId(request));
    }

    @PostMapping("/business-spaces/{spaceId}/join-requests/cancel")
    OrganizationService.BusinessSpace cancelBusinessSpaceRequest(@PathVariable UUID spaceId,
            HttpServletRequest request) {
        return organizationService.cancelBusinessSpaceRequest(principal(request), spaceId, requestId(request));
    }

    @PostMapping("/business-spaces/{spaceId}/members")
    OrganizationService.BusinessSpace inviteBusinessSpaceMembers(@PathVariable UUID spaceId,
            @Valid @RequestBody BusinessSpaceMemberInvitation body, HttpServletRequest request) {
        return organizationService.inviteBusinessSpaceMembers(principal(request), spaceId, body.userIds(),
                requestId(request));
    }

    @DeleteMapping("/business-spaces/{spaceId}/members/me")
    OrganizationService.BusinessSpace leaveBusinessSpace(@PathVariable UUID spaceId, HttpServletRequest request) {
        return organizationService.leaveBusinessSpace(principal(request), spaceId, requestId(request));
    }

    private AuthPrincipal principal(HttpServletRequest request) {
        return AuthContext.require(request);
    }

    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }

    public record DepartmentRequest(UUID parentId, @NotBlank @Size(max = 120) String name, int sortOrder) { }
    public record PositionRequest(@NotBlank @Size(max = 120) String name, @Size(max = 500) String description) { }
    public record MemberOrganizationRequest(
            @Size(max = 80) String employeeNo,
            @Pattern(regexp = "^$|^[+0-9() -]{6,40}$", message = "手机号格式不正确") String phone,
            @Email @Size(max = 200) String email,
            UUID managerUserId,
            @NotEmpty @Size(max = 500) List<@NotNull UUID> departmentIds,
            UUID primaryDepartmentId,
            UUID positionId) { }
    public record RoleRequest(@NotBlank @Size(max = 120) String name, @Size(max = 500) String description,
            @Size(max = 500) List<@NotBlank @Size(max = 120) String> permissions) {
        public RoleRequest {
            permissions = permissions == null ? List.of() : List.copyOf(permissions);
        }
    }
    public record RolePermissionsRequest(@Size(max = 500) List<@NotBlank @Size(max = 120) String> permissions) {
        public RolePermissionsRequest {
            permissions = permissions == null ? List.of() : List.copyOf(permissions);
        }
    }
    public record RoleAssignmentRequest(@NotNull UUID roleId, @NotNull UUID userId,
            @NotBlank @Pattern(regexp = "TENANT|DEPARTMENT|SELF") String scopeType,
            UUID scopeDepartmentId) { }
    public record MemberClassificationRequest(@NotNull OrganizationService.MemberType memberType,
            @Size(max = 200) String externalOrganization) { }
    public record ContactPreferenceRequest(boolean favorite, boolean blocked) { }
    public record BusinessSpaceRequest(@NotBlank @Size(max = 120) String name,
            @Size(max = 500) String description,
            @NotBlank @Pattern(regexp = "TENANT|DEPARTMENT|MEMBERS_ONLY") String visibility,
            UUID visibilityDepartmentId,
            @NotBlank @Pattern(regexp = "OPEN|APPROVAL|INVITE_ONLY") String joinRule,
            @Size(max = 500) List<@NotNull UUID> administratorUserIds) {
        public BusinessSpaceRequest {
            administratorUserIds = administratorUserIds == null ? List.of() : List.copyOf(administratorUserIds);
        }
    }
    public record BusinessSpaceRegionRequest(@NotBlank @Size(max = 120) String name, int sortOrder) { }
    public record BusinessSpaceUpdateRequest(@NotBlank @Size(max = 120) String name,
            @Size(max = 500) String description,
            @NotBlank @Pattern(regexp = "TENANT|DEPARTMENT|MEMBERS_ONLY") String visibility,
            UUID visibilityDepartmentId,
            @NotBlank @Pattern(regexp = "OPEN|APPROVAL|INVITE_ONLY") String joinRule,
            @NotBlank @Pattern(regexp = "ACTIVE|DISABLED") String status,
            @Size(max = 500) List<@NotNull UUID> administratorUserIds) {
        public BusinessSpaceUpdateRequest {
            administratorUserIds = administratorUserIds == null ? List.of() : List.copyOf(administratorUserIds);
        }
    }
    public record BusinessSpaceJoinRequest(@Size(max = 500) String reason) { }
    public record BusinessSpaceDecisionRequest(boolean approve) { }
    public record BusinessSpaceMemberInvitation(
            @NotEmpty @Size(max = 500) List<@NotNull UUID> userIds) { }
}
