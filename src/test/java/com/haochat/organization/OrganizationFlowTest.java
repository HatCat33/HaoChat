package com.haochat.organization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class OrganizationFlowTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired
    private IdentityService identityService;

    @Autowired
    private OrganizationService organizationService;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("DELETE FROM in_app_notifications");
        jdbc.execute("DELETE FROM group_messages");
        jdbc.execute("DELETE FROM group_members");
        jdbc.execute("DELETE FROM group_chats");
        jdbc.execute("DELETE FROM realtime_connection_tickets");
        jdbc.execute("DELETE FROM direct_messages");
        jdbc.execute("DELETE FROM direct_conversation_members");
        jdbc.execute("DELETE FROM direct_conversations");
        jdbc.execute("DELETE FROM organization_role_assignments");
        jdbc.execute("DELETE FROM organization_role_permissions");
        jdbc.execute("DELETE FROM organization_roles");
        jdbc.execute("DELETE FROM department_memberships");
        jdbc.execute("DELETE FROM positions");
        jdbc.execute("DELETE FROM departments");
        jdbc.execute("DELETE FROM audit_events");
        jdbc.execute("DELETE FROM auth_sessions");
        jdbc.execute("DELETE FROM identity_verification_challenges");
        jdbc.execute("DELETE FROM invitations");
        jdbc.execute("DELETE FROM users");
        jdbc.execute("DELETE FROM login_attempts");
        jdbc.execute("DELETE FROM tenants");
    }

    @Test
    void tenantAdministratorManagesOrganizationRolesAndSensitiveDirectory() {
        TestTenant tenant = tenant("org-admin-a");
        OrganizationService.Department engineering = organizationService.createDepartment(tenant.admin(), null,
                "研发中心", 10, "create-department");
        OrganizationService.Department platform = organizationService.createDepartment(tenant.admin(),
                engineering.id(), "平台部", 10, "create-department");
        OrganizationService.Position engineer = organizationService.createPosition(tenant.admin(), "工程师",
                "负责产品研发", "create-position");
        IdentityService.UserResult member = identityService.createUser(tenant.admin(), "member", "成员甲",
                "strong-password-2", "create-user");

        OrganizationService.Member updated = organizationService.updateMemberOrganization(tenant.admin(), member.id(),
                "E-001", "13800138000", "member@example.com", tenant.admin().userId(), List.of(platform.id()),
                platform.id(), engineer.id(), "update-member");
        OrganizationService.Role role = organizationService.createRole(tenant.admin(), "部门管理员", "管理授权部门",
                List.of("org.department.manage", "org.member.manage"), "create-role");
        OrganizationService.Assignment assignment = organizationService.assignRole(tenant.admin(), role.id(),
                member.id(), "DEPARTMENT", engineering.id(),
                "assign-role");

        assertThat(updated.phone()).isEqualTo("13800138000");
        assertThat(organizationService.departments(tenant.admin())).hasSize(2);
        assertThat(organizationService.roles(tenant.admin())).singleElement()
                .satisfies(value -> assertThat(value.permissions()).containsExactlyInAnyOrder(
                        "org.department.manage", "org.member.manage"));
        assertThat(organizationService.permissions(tenant.admin())).extracting(OrganizationService.Permission::code)
                .contains("org.role.manage", "org.member.sensitive.read");
        assertThat(organizationService.assignments(tenant.admin())).extracting(OrganizationService.Assignment::id)
                .containsExactly(assignment.id());
        assertThat(organizationService.auditEvents(tenant.admin(), 100)).isNotEmpty();
        organizationService.revokeAssignment(tenant.admin(), assignment.id(), "revoke-role");
        assertThat(organizationService.assignments(tenant.admin())).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE tenant_id = ? AND event_type LIKE 'ORG%'",
                Integer.class, tenant.tenantId())).isGreaterThanOrEqualTo(2);
    }

    @Test
    void departmentAdministratorIsRestrictedToAssignedSubtree() {
        TestTenant tenant = tenant("org-scope-a");
        OrganizationService.Department engineering = organizationService.createDepartment(tenant.admin(), null,
                "研发中心", 10, "create");
        OrganizationService.Department platform = organizationService.createDepartment(tenant.admin(),
                engineering.id(), "平台部", 10, "create");
        OrganizationService.Department finance = organizationService.createDepartment(tenant.admin(), null,
                "财务中心", 20, "create");
        IdentityService.UserResult manager = identityService.createUser(tenant.admin(), "dept-admin", "部门管理员",
                "strong-password-2", "create-user");
        identityService.createUser(tenant.admin(), "finance-member", "财务成员", "strong-password-3", "create-user");
        OrganizationService.Role role = organizationService.createRole(tenant.admin(), "范围管理员", null,
                List.of("org.department.manage", "org.member.manage"), "create-role");
        organizationService.assignRole(tenant.admin(), role.id(), manager.id(), "DEPARTMENT", engineering.id(),
                "assign-role");
        AuthPrincipal scopedAdmin = principal(tenant.tenantId(), manager);

        OrganizationService.Department child = organizationService.createDepartment(scopedAdmin, platform.id(),
                "基础架构组", 10, "scoped-create");
        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class,
                () -> organizationService.createDepartment(scopedAdmin, finance.id(), "会计组", 10,
                        "forbidden-create"));
        ResponseStatusException rootForbidden = assertThrows(ResponseStatusException.class,
                () -> organizationService.createDepartment(scopedAdmin, null, "越权根部门", 30,
                        "forbidden-root"));

        assertThat(child.parentId()).isEqualTo(platform.id());
        assertThat(forbidden.getStatusCode().value()).isEqualTo(403);
        assertThat(rootForbidden.getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void ordinaryMemberDirectoryIsMaskedAndCannotSearchSensitiveFields() {
        TestTenant tenant = tenant("org-directory-a");
        OrganizationService.Department department = organizationService.createDepartment(tenant.admin(), null,
                "产品部", 10, "create");
        IdentityService.UserResult member = identityService.createUser(tenant.admin(), "ordinary", "普通成员",
                "strong-password-2", "create-user");
        identityService.createUser(tenant.admin(), "target", "目标成员", "strong-password-3", "create-user");
        UUID targetId = jdbc.queryForObject("SELECT id FROM users WHERE tenant_id = ? AND username = 'target'",
                UUID.class, tenant.tenantId());
        organizationService.updateMemberOrganization(tenant.admin(), targetId, "P-002", "13900139000",
                "target@example.com", null, List.of(department.id()), department.id(), null, "update-member");
        organizationService.updateMemberOrganization(tenant.admin(), member.id(), "P-001", "13800138000",
                "ordinary@example.com", null, List.of(department.id()), department.id(), null, "update-member");
        OrganizationService.Role selfReader = organizationService.createRole(tenant.admin(), "本人资料查看", null,
                List.of("org.member.sensitive.read"), "create-role");
        organizationService.assignRole(tenant.admin(), selfReader.id(), member.id(), "SELF", null, "assign-self");
        AuthPrincipal ordinary = principal(tenant.tenantId(), member);

        OrganizationService.Member visible = organizationService.directory(ordinary, "目标成员", null).getFirst();
        OrganizationService.Member self = organizationService.directory(ordinary, "普通成员", null).getFirst();

        assertThat(visible.phone()).isNull();
        assertThat(visible.email()).isNull();
        assertThat(visible.employeeNo()).isEqualTo("P-002");
        assertThat(self.phone()).isEqualTo("13800138000");
        assertThat(self.email()).isEqualTo("ordinary@example.com");
        assertThat(organizationService.directory(ordinary, "13900139000", null)).isEmpty();
        assertThat(organizationService.directory(ordinary, "target@example.com", null)).isEmpty();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> organizationService.createPosition(ordinary, "越权岗位", null, "forbidden"))
                .getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void crossTenantObjectsAreNotVisibleOrAssignable() {
        TestTenant first = tenant("org-isolation-a");
        TestTenant second = tenant("org-isolation-b");
        OrganizationService.Department foreignDepartment = organizationService.createDepartment(second.admin(), null,
                "外部企业部门", 10, "create");
        IdentityService.UserResult firstMember = identityService.createUser(first.admin(), "member", "企业甲成员",
                "strong-password-2", "create-user");
        OrganizationService.Role firstRole = organizationService.createRole(first.admin(), "企业甲角色", null,
                List.of("org.member.manage"), "create-role");

        ResponseStatusException departmentNotFound = assertThrows(ResponseStatusException.class,
                () -> organizationService.updateMemberOrganization(first.admin(), firstMember.id(), "A-001", null,
                        null, null, List.of(foreignDepartment.id()), foreignDepartment.id(), null, "cross-tenant"));
        ResponseStatusException userNotFound = assertThrows(ResponseStatusException.class,
                () -> organizationService.assignRole(first.admin(), firstRole.id(), second.admin().userId(), "TENANT",
                        null, "cross-tenant"));

        assertThat(departmentNotFound.getStatusCode().value()).isEqualTo(404);
        assertThat(userNotFound.getStatusCode().value()).isEqualTo(404);
        assertThat(organizationService.departments(first.admin())).isEmpty();
    }

    @Test
    void preventsDepartmentCyclesAndDeletingNonEmptyDepartment() {
        TestTenant tenant = tenant("org-integrity-a");
        OrganizationService.Department parent = organizationService.createDepartment(tenant.admin(), null, "父部门",
                10, "create");
        OrganizationService.Department child = organizationService.createDepartment(tenant.admin(), parent.id(),
                "子部门", 10, "create");

        ResponseStatusException cycle = assertThrows(ResponseStatusException.class,
                () -> organizationService.updateDepartment(tenant.admin(), parent.id(), child.id(), "父部门", 10,
                        "cycle"));
        ResponseStatusException nonEmpty = assertThrows(ResponseStatusException.class,
                () -> organizationService.archiveDepartment(tenant.admin(), parent.id(), "delete"));

        assertThat(cycle.getStatusCode().value()).isEqualTo(400);
        assertThat(nonEmpty.getStatusCode().value()).isEqualTo(409);
    }

    private TestTenant tenant(String code) {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(code, code, "admin", "管理员",
                "strong-password-1", "bootstrap");
        return new TestTenant(bootstrap.tenantId(),
                new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin", "管理员", "TENANT_ADMIN"));
    }

    private AuthPrincipal principal(UUID tenantId, IdentityService.UserResult user) {
        return new AuthPrincipal(tenantId, user.id(), user.username(), user.displayName(), user.role());
    }

    private record TestTenant(UUID tenantId, AuthPrincipal admin) { }
}
