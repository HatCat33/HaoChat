package com.haochat.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationPreferenceApiTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void clean() {
        jdbc.execute("DELETE FROM user_notification_preferences");
        jdbc.execute("DELETE FROM tenant_message_policies");
        jdbc.execute("DELETE FROM audit_events");
        jdbc.execute("DELETE FROM auth_sessions");
        jdbc.execute("DELETE FROM identity_verification_challenges");
        jdbc.execute("DELETE FROM invitations");
        jdbc.execute("DELETE FROM users");
        jdbc.execute("DELETE FROM login_attempts");
        jdbc.execute("DELETE FROM tenants");
    }

    @Test void enterprisePreviewOverridesPersonalPreferenceAndQuietHoursSupportMidnight() throws Exception {
        String token = bootstrapAndLogin("notification-pref");
        mockMvc.perform(put("/api/v1/notifications/preference").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                        {"quietHoursEnabled":true,"quietStart":"22:00","quietEnd":"08:00",
                         "previewEnabled":true,"mutedCategories":["GROUP","FILE"]}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.quietHoursEnabled").value(true))
                .andExpect(jsonPath("$.requestedPreviewEnabled").value(true))
                .andExpect(jsonPath("$.effectivePreviewEnabled").value(false))
                .andExpect(jsonPath("$.sensitiveScreenCaptureBlocked").value(true))
                .andExpect(jsonPath("$.dynamicWatermarkEnabled").value(true));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type = 'NOTIFICATION_PREFERENCE_CHANGED'",
                Integer.class)).isEqualTo(1);
        mockMvc.perform(put("/api/v1/notifications/preference").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                        {"quietHoursEnabled":true,"quietStart":"09:00","quietEnd":"09:00",
                         "previewEnabled":false,"mutedCategories":[]}
                        """))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/notifications/preference"))
                .andExpect(status().isUnauthorized());
    }

    @Test void notificationListRemovesBodyUntilEnterpriseAndUserBothAllowPreview() throws Exception {
        String token = bootstrapAndLogin("notification-body");
        var tenantAndUser = jdbc.queryForMap("SELECT tenant_id, id user_id FROM users WHERE username = 'admin'");
        jdbc.update("INSERT INTO in_app_notifications "
                + "(id, tenant_id, user_id, notification_type, resource_type, resource_id, body_preview) "
                + "VALUES (gen_random_uuid(), ?, ?, 'GROUP_MENTION', 'GROUP', gen_random_uuid(), '敏感正文')",
                tenantAndUser.get("tenant_id"), tenantAndUser.get("user_id"));
        mockMvc.perform(get("/api/v1/notifications").header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].bodyPreview").doesNotExist());

        jdbc.update("INSERT INTO tenant_message_policies "
                + "(tenant_id, notification_preview_enabled, updated_by) VALUES (?, TRUE, ?)",
                tenantAndUser.get("tenant_id"), tenantAndUser.get("user_id"));
        mockMvc.perform(put("/api/v1/notifications/preference").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                        {"quietHoursEnabled":false,"previewEnabled":true,"mutedCategories":[]}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.effectivePreviewEnabled").value(true));
        mockMvc.perform(get("/api/v1/notifications").header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].bodyPreview").value("敏感正文"));
    }

    private String bootstrapAndLogin(String tenantCode) throws Exception {
        mockMvc.perform(post("/api/v1/identity/bootstrap").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tenantCode", tenantCode, "tenantName", tenantCode, "username", "admin",
                                "displayName", "管理员", "password", "strong-password-1"))))
                .andExpect(status().isCreated());
        String response = mockMvc.perform(post("/api/v1/identity/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tenantCode", tenantCode, "username", "admin", "password", "strong-password-1"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("accessToken").asText();
    }
    private String bearer(String token) { return "Bearer " + token; }
}
