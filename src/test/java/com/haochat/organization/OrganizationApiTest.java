package com.haochat.organization;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.ObjectMapper;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrganizationApiTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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
    void organizationApiRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/organization/departments"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void administratorCanCreateDepartmentWhileMemberCannot() throws Exception {
        Credentials credentials = bootstrapAndLogin("api-tenant-a");
        String memberBody = objectMapper.writeValueAsString(Map.of(
                "username", "member", "displayName", "普通成员", "password", "strong-password-2"));
        mockMvc.perform(post("/api/v1/identity/users")
                        .header("Authorization", bearer(credentials.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(memberBody))
                .andExpect(status().isCreated());
        String memberToken = login("api-tenant-a", "member", "strong-password-2");
        String departmentBody = objectMapper.writeValueAsString(Map.of("name", "研发中心", "sortOrder", 10));

        mockMvc.perform(post("/api/v1/organization/departments")
                        .header("Authorization", bearer(credentials.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(departmentBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("研发中心"));
        mockMvc.perform(post("/api/v1/organization/departments")
                        .header("Authorization", bearer(memberToken))
                        .contentType(MediaType.APPLICATION_JSON).content(
                                objectMapper.writeValueAsString(Map.of("name", "越权部门", "sortOrder", 20))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void externalClassificationFavoritesAndBlacklistAreTenantScopedAndAudited() throws Exception {
        Credentials credentials = bootstrapAndLogin("api-external-contacts");
        String memberId = createUser(credentials.adminToken(), "member", "内部成员", "strong-password-2");
        String externalId = createUser(credentials.adminToken(), "external", "供应商人员", "strong-password-3");
        String memberToken = login("api-external-contacts", "member", "strong-password-2");

        mockMvc.perform(put("/api/v1/organization/members/{userId}/classification", externalId)
                        .header("Authorization", bearer(memberToken)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberType\":\"EXTERNAL\",\"externalOrganization\":\"供应商甲\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/organization/members/{userId}/classification", externalId)
                        .header("Authorization", bearer(credentials.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberType\":\"EXTERNAL\",\"externalOrganization\":\"供应商甲\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.memberType").value("EXTERNAL"))
                .andExpect(jsonPath("$.externalOrganization").value("供应商甲"))
                .andExpect(jsonPath("$.employeeNo").doesNotExist())
                .andExpect(jsonPath("$.primaryDepartmentId").doesNotExist());

        mockMvc.perform(put("/api/v1/organization/contacts/{userId}/preference", externalId)
                        .header("Authorization", bearer(memberToken)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"favorite\":true,\"blocked\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.favorite").value(true))
                .andExpect(jsonPath("$.blocked").value(true));
        mockMvc.perform(get("/api/v1/organization/directory").header("Authorization", bearer(memberToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + externalId + "')].memberType").value("EXTERNAL"))
                .andExpect(jsonPath("$[?(@.id == '" + externalId + "')].favorite").value(true))
                .andExpect(jsonPath("$[?(@.id == '" + externalId + "')].blocked").value(true));

        mockMvc.perform(put("/api/v1/organization/contacts/{userId}/preference", memberId)
                        .header("Authorization", bearer(credentials.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"favorite\":false,\"blocked\":true}"))
                .andExpect(status().isForbidden());
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_events WHERE event_type = 'MEMBER_CLASSIFICATION_CHANGED'", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void organizationAdminPageContainsNoEmbeddedBusinessData() throws Exception {
        mockMvc.perform(get("/admin/organization"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/admin/organization.html"));
        mockMvc.perform(get("/assets/organization-directory.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("createOrganizationDirectory")));
        mockMvc.perform(get("/admin/organization.html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(
                        result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .contains("HaoChat 企业组织管理", "replaceChildren", "/assets/haochat-design.css",
                                "directoryDepartment", "memberEditor", "/assets/organization-directory.js",
                                "sessionStorage.getItem(\"haochatSession\")", "state.me.role === \"TENANT_ADMIN\"")
                        .doesNotContain("id=\"token\"", "登录接口返回的 accessToken", "innerHTML"));
    }

    private Credentials bootstrapAndLogin(String tenantCode) throws Exception {
        String bootstrapBody = objectMapper.writeValueAsString(Map.of(
                "tenantCode", tenantCode, "tenantName", tenantCode, "username", "admin",
                "displayName", "管理员", "password", "strong-password-1"));
        mockMvc.perform(post("/api/v1/identity/bootstrap")
                        .contentType(MediaType.APPLICATION_JSON).content(bootstrapBody))
                .andExpect(status().isCreated());
        return new Credentials(login(tenantCode, "admin", "strong-password-1"));
    }

    private String createUser(String adminToken, String username, String displayName, String password) throws Exception {
        String response = mockMvc.perform(post("/api/v1/identity/users")
                        .header("Authorization", bearer(adminToken)).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username, "displayName", displayName, "password", password))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    private String login(String tenantCode, String username, String password) throws Exception {
        String loginBody = objectMapper.writeValueAsString(Map.of(
                "tenantCode", tenantCode, "username", username, "password", password));
        String response = mockMvc.perform(post("/api/v1/identity/login")
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private record Credentials(String adminToken) { }
}
