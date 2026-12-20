package com.haochat.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"management.health.redis.enabled=false",
        "haochat.files.storage-path=target/test-files-api"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecureFileApiTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("DELETE FROM in_app_notifications");
        jdbc.execute("DELETE FROM group_messages");
        jdbc.execute("DELETE FROM group_members");
        jdbc.execute("DELETE FROM group_chats");
        jdbc.execute("DELETE FROM direct_messages");
        jdbc.execute("DELETE FROM direct_conversation_members");
        jdbc.execute("DELETE FROM direct_conversations");
        jdbc.execute("DELETE FROM file_access_tickets");
        jdbc.execute("DELETE FROM file_permissions");
        jdbc.execute("DELETE FROM stored_files");
        jdbc.execute("DELETE FROM tenant_file_policies");
        jdbc.execute("DELETE FROM audit_events");
        jdbc.execute("DELETE FROM auth_sessions");
        jdbc.execute("DELETE FROM identity_verification_challenges");
        jdbc.execute("DELETE FROM invitations");
        jdbc.execute("DELETE FROM users");
        jdbc.execute("DELETE FROM login_attempts");
        jdbc.execute("DELETE FROM tenants");
    }

    @Test
    void uploadSendPreviewDownloadAndCrossTenantIsolationWorkOverHttp() throws Exception {
        Accounts first = accounts("file-api-a");
        Accounts second = accounts("file-api-b");
        String conversation = mockMvc.perform(post("/api/v1/messaging/conversations")
                        .header("Authorization", bearer(first.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("peerUserId", first.memberId()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String conversationId = objectMapper.readTree(conversation).get("id").asText();
        byte[] pdf = "%PDF-1.4\nsecure".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "合同.pdf", "application/pdf", pdf);
        String upload = mockMvc.perform(multipart("/api/v1/files").file(file)
                        .header("Authorization", bearer(first.ownerToken())))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.displayName").value("合同.pdf"))
                .andExpect(jsonPath("$.previewSupported").value(true))
                .andReturn().getResponse().getContentAsString();
        String fileId = objectMapper.readTree(upload).get("id").asText();

        mockMvc.perform(get("/api/v1/files").param("status", "AVAILABLE")
                        .header("Authorization", bearer(first.ownerToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(fileId))
                .andExpect(jsonPath("$[0].status").value("AVAILABLE"));

        mockMvc.perform(post("/api/v1/messaging/conversations/{id}/file-messages", conversationId)
                        .header("Authorization", bearer(first.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "fileId", fileId))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.messageType").value("FILE"))
                .andExpect(jsonPath("$.fileId").value(fileId));
        mockMvc.perform(get("/api/v1/files/{id}", fileId)
                        .header("Authorization", bearer(first.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.permissions[?(@ == 'PREVIEW')]").exists());
        mockMvc.perform(get("/api/v1/files/search").param("query", "合同")
                        .header("Authorization", bearer(first.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(fileId));
        mockMvc.perform(get("/api/v1/files/search").param("query", "合同")
                        .header("Authorization", bearer(second.ownerToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/v1/files/search").param("query", "合")
                        .header("Authorization", bearer(first.memberToken())))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type = 'FILE_METADATA_VIEWED' "
                + "AND target_id = ?", Integer.class, fileId)).isEqualTo(1);

        String ticketBody = mockMvc.perform(post("/api/v1/files/{id}/access-ticket", fileId)
                        .header("Authorization", bearer(first.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"PREVIEW\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String ticket = objectMapper.readTree(ticketBody).get("ticket").asText();
        byte[] downloaded = mockMvc.perform(get("/api/v1/files/{id}/content", fileId)
                        .param("action", "PREVIEW").param("ticket", ticket)
                        .header("Authorization", bearer(first.memberToken())))
                .andExpect(status().isOk()).andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Cache-Control", "private, no-store, max-age=0"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(downloaded).isEqualTo(pdf);

        mockMvc.perform(get("/api/v1/files/{id}", fileId)
                        .header("Authorization", bearer(second.ownerToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/files/{id}/content", fileId).param("action", "PREVIEW")
                        .param("ticket", ticket).header("Authorization", bearer(first.ownerToken())))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsDisguisedAndUnauthenticatedUploads() throws Exception {
        Accounts accounts = accounts("file-api-invalid");
        MockMultipartFile disguised = new MockMultipartFile("file", "伪装.png", "image/png",
                "not a png".getBytes());
        mockMvc.perform(multipart("/api/v1/files").file(disguised)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("REQUEST_REJECTED"));
        mockMvc.perform(multipart("/api/v1/files").file(disguised)).andExpect(status().isUnauthorized());
    }

    @Test
    void lifecycleAndPolicyContractsWorkOverHttp() throws Exception {
        Accounts accounts = accounts("file-api-lifecycle");
        byte[] first = "%PDF-1.4\nhttp-one".getBytes();
        MockMultipartFile initial = new MockMultipartFile("file", "流程.pdf", "application/pdf", first);
        String upload = mockMvc.perform(multipart("/api/v1/files").file(initial)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.currentVersion").value(1))
                .andReturn().getResponse().getContentAsString();
        String fileId = objectMapper.readTree(upload).get("id").asText();

        mockMvc.perform(put("/api/v1/files/{id}/name", fileId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"流程终稿.pdf\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("流程终稿.pdf"));
        mockMvc.perform(post("/api/v1/files/{id}/permissions", fileId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userId", accounts.memberId(),
                                "permissions", new String[] {"VIEW_METADATA", "PREVIEW"}))))
                .andExpect(status().isOk());

        String ticketBody = mockMvc.perform(post("/api/v1/files/{id}/access-ticket", fileId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"PREVIEW\",\"versionNo\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.versionNo").value(1))
                .andReturn().getResponse().getContentAsString();
        String ticket = objectMapper.readTree(ticketBody).get("ticket").asText();
        mockMvc.perform(get("/api/v1/files/{id}/content", fileId).param("action", "PREVIEW")
                        .param("ticket", ticket).header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(header().exists("X-HaoChat-Watermark"));

        mockMvc.perform(delete("/api/v1/files/{id}/permissions", fileId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userId", accounts.memberId(),
                                "permissions", new String[] {"PREVIEW"}))))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/files/{id}/content", fileId).param("action", "PREVIEW")
                        .param("ticket", ticket).header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/files/policy").header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.externalSharingEnabled").value(false));
        mockMvc.perform(put("/api/v1/files/policy").header("Authorization", bearer(accounts.memberToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"externalSharingEnabled\":true,\"watermarkEnabled\":true}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/files/policy").header("Authorization", bearer(accounts.ownerToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"externalSharingEnabled\":true,\"watermarkEnabled\":true,"
                                + "\"retentionDays\":90,\"dynamicWatermarkEnabled\":true,"
                                + "\"externalOfficeEnabled\":false,"
                                + "\"externalOfficeAdapter\":\"onlyoffice-compatible\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.externalSharingEnabled").value(true))
                .andExpect(jsonPath("$.retentionDays").value(90))
                .andExpect(jsonPath("$.dynamicWatermarkEnabled").value(true))
                .andExpect(jsonPath("$.externalOfficeEnabled").value(false))
                .andExpect(jsonPath("$.externalOfficeAdapter").value("disabled"));

        mockMvc.perform(get("/api/v1/admin/enterprise/documents/audit")
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/enterprise/documents/audit")
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.eventType == 'TENANT_FILE_POLICY_CHANGED')]").exists());

        mockMvc.perform(delete("/api/v1/files/{id}", fileId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"DELETE\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/files").param("status", "DELETED")
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(fileId))
                .andExpect(jsonPath("$[0].canRestore").value(true));
        mockMvc.perform(get("/api/v1/files").param("status", "DELETED")
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(post("/api/v1/files/{id}/restore", fileId)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("AVAILABLE"));
    }

    private Accounts accounts(String tenantCode) throws Exception {
        mockMvc.perform(post("/api/v1/identity/bootstrap").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("tenantCode", tenantCode, "tenantName", tenantCode, "username", "owner",
                                "displayName", "所有者", "password", "strong-password-1"))))
                .andExpect(status().isCreated());
        String ownerToken = login(tenantCode, "owner", "strong-password-1");
        String created = mockMvc.perform(post("/api/v1/identity/users")
                        .header("Authorization", bearer(ownerToken)).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "member", "displayName", "成员",
                                "password", "strong-password-2"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID memberId = UUID.fromString(objectMapper.readTree(created).get("id").asText());
        return new Accounts(ownerToken, login(tenantCode, "member", "strong-password-2"), memberId);
    }

    private String login(String tenantCode, String username, String password) throws Exception {
        String response = mockMvc.perform(post("/api/v1/identity/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("tenantCode", tenantCode, "username", username, "password", password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("accessToken").asText();
    }

    private String json(Object value) { return objectMapper.writeValueAsString(value); }
    private String bearer(String token) { return "Bearer " + token; }
    private record Accounts(String ownerToken, String memberToken, UUID memberId) { }
}
