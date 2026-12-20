package com.haochat.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haochat.identity.AuthPrincipal;
import com.haochat.integration.infrastructure.WebhookDispatcher;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "management.health.redis.enabled=false",
        "haochat.security.rate-limit.enabled=false",
        "haochat.realtime.enabled=false",
        "haochat.open-platform.rate-limit.backend=memory",
        "haochat.open-platform.webhooks.signing-master-key=0123456789abcdef0123456789abcdef"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenPlatformFlowTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired OpenPlatformService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired WebhookSigner signer;

    private UUID tenantA;
    private UUID tenantB;
    private UUID adminA;
    private UUID adminB;
    private AuthPrincipal actorA;
    private AuthPrincipal actorB;
    private HttpServer receiver;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM open_platform_audit_events");
        jdbc.update("DELETE FROM open_platform_bot_requests");
        jdbc.update("DELETE FROM open_platform_bot_installations");
        jdbc.update("DELETE FROM open_platform_bot_identities");
        jdbc.update("DELETE FROM open_platform_webhook_attempts");
        jdbc.update("DELETE FROM open_platform_webhook_deliveries");
        jdbc.update("DELETE FROM open_platform_webhook_subscriptions");
        jdbc.update("DELETE FROM open_platform_access_tokens");
        jdbc.update("DELETE FROM open_platform_credentials");
        jdbc.update("DELETE FROM open_platform_applications");
        jdbc.update("DELETE FROM audit_events");
        jdbc.update("DELETE FROM direct_messages");
        jdbc.update("DELETE FROM direct_conversation_members");
        jdbc.update("DELETE FROM direct_conversations");
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM tenants");
        tenantA = UUID.randomUUID();
        tenantB = UUID.randomUUID();
        adminA = UUID.randomUUID();
        adminB = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_code, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                tenantA, "open-a", "Open A");
        jdbc.update("INSERT INTO tenants (id, tenant_code, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                tenantB, "open-b", "Open B");
        jdbc.update("""
                INSERT INTO users (id, tenant_id, username, display_name, password_hash, status, role)
                VALUES (?, ?, 'admin-a', 'Admin A', 'disabled', 'ACTIVE', 'TENANT_ADMIN')
                """, adminA, tenantA);
        jdbc.update("""
                INSERT INTO users (id, tenant_id, username, display_name, password_hash, status, role)
                VALUES (?, ?, 'admin-b', 'Admin B', 'disabled', 'ACTIVE', 'TENANT_ADMIN')
                """, adminB, tenantB);
        actorA = new AuthPrincipal(tenantA, adminA, "admin-a", "Admin A", "TENANT_ADMIN");
        actorB = new AuthPrincipal(tenantB, adminB, "admin-b", "Admin B", "TENANT_ADMIN");
    }

    @AfterEach
    void stopReceiver() {
        if (receiver != null) receiver.stop(0);
    }

    @Test
    void applicationSecretMachineAuthenticationIsolationScopeRevocationAndRateLimits() {
        OpenPlatformService.CreatedApplication created = createApp(actorA, List.of("bot.text.send"), 2, 3);
        UUID appId = created.application().id();
        String secret = created.clientSecret();
        assertThat(secret).startsWith("hc_app_");
        assertThat(service.applications(actorA).getFirst().credentials().getFirst().prefix())
                .isEqualTo(secret.substring(0, 15));
        assertThat(service.applications(actorA).toString()).doesNotContain(secret);
        assertThat(jdbc.queryForObject("SELECT secret_hash FROM open_platform_credentials WHERE application_id = ?",
                String.class, appId)).doesNotContain(secret).startsWith("$2");
        assertThat(service.applications(actorB)).isEmpty();
        assertThatThrownBy(() -> service.updateApplication(actorB, appId, "x", "ACTIVE",
                List.of("bot.text.send"), List.of("127.0.0.1/32"), 2, 3, "cross"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_RESOURCE_NOT_FOUND");

        OpenPlatformService.TokenResponse token = service.issueToken(appId, secret, "127.0.0.1", "token-1");
        MachinePrincipal machine = service.resolveToken(token.accessToken(), "127.0.0.1", "use-1");
        assertThat(machine.tenantId()).isEqualTo(tenantA);
        assertThat(machine.hasScope("bot.text.send")).isTrue();
        assertThat(service.consumeRateLimit(machine).allowed()).isTrue();
        assertThat(service.consumeRateLimit(machine).allowed()).isTrue();
        assertThat(service.consumeRateLimit(machine).allowed()).isFalse();
        assertThatThrownBy(() -> service.issueToken(appId, secret, "10.0.0.1", "ip-denied"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_IP_NOT_ALLOWED");

        service.revokeCredentials(actorA, appId, "revoke");
        assertThatThrownBy(() -> service.resolveToken(token.accessToken(), "127.0.0.1", "revoked"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_CREDENTIAL_INVALID");
        assertThatThrownBy(() -> service.issueToken(appId, secret, "127.0.0.1", "revoked-secret"))
                .isInstanceOf(OpenPlatformException.class);

        assertThatThrownBy(() -> service.createApplication(actorA, "bad scope", List.of("admin.all"),
                List.of("127.0.0.1/32"), 2, 3, null, "bad-scope"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_SCOPE_INVALID");

        OpenPlatformService.CreatedApplication expired = createApp(actorA, List.of("bot.text.send"), 10, 20);
        jdbc.update("UPDATE open_platform_credentials SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 second' "
                + "WHERE application_id = ?", expired.application().id());
        assertThatThrownBy(() -> service.issueToken(expired.application().id(), expired.clientSecret(),
                "127.0.0.1", "expired-secret"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_CREDENTIAL_INVALID");

        OpenPlatformService.CreatedApplication rotatedApp = createApp(actorA, List.of("bot.text.send"), 10, 20);
        OpenPlatformService.CredentialSecret rotated = service.rotateCredential(actorA,
                rotatedApp.application().id(), Instant.now().plus(Duration.ofDays(60)), "rotate-secret");
        assertThat(rotated.clientSecret()).startsWith("hc_app_").isNotEqualTo(rotatedApp.clientSecret());
        assertThat(service.applications(actorA).toString())
                .doesNotContain(rotated.clientSecret(), rotatedApp.clientSecret());
        assertThatThrownBy(() -> service.issueToken(rotatedApp.application().id(), rotatedApp.clientSecret(),
                "127.0.0.1", "old-rotated-secret"))
                .isInstanceOf(OpenPlatformException.class);
        service.updateApplication(actorA, rotatedApp.application().id(), "revoked", "REVOKED",
                List.of("bot.text.send"), List.of("127.0.0.1/32"), 10, 20, "revoke-app");
        assertThatThrownBy(() -> service.updateApplication(actorA, rotatedApp.application().id(), "reactivate",
                "ACTIVE", List.of("bot.text.send"), List.of("127.0.0.1/32"), 10, 20, "reactivate-app"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_APPLICATION_REVOKED");
    }

    @Test
    void platformRecordsAreServedWithTheAdminPage() throws Exception {
        var page = mvc.perform(get("/admin/open-platform.html")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(page).contains("/assets/open-platform-records.js", "deliveryQuery", "deliveryStatus", "auditQuery");
        var script = mvc.perform(get("/assets/open-platform-records.js")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(script).contains("createPlatformRecords", "webhook-deliveries", "replayNote");
    }

    @Test
    void humanAndMachineSessionsAreSeparatedAtHttpBoundary() throws Exception {
        OpenPlatformService.CreatedApplication created = createApp(actorA, List.of("bot.text.send"), 10, 20);
        OpenPlatformService.TokenResponse token = service.issueToken(created.application().id(),
                created.clientSecret(), "127.0.0.1", "token-http");

        mvc.perform(get("/api/v1/open-platform/admin/applications"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.requestId").isNotEmpty());
        mvc.perform(get("/api/v1/open-platform/admin/applications")
                        .header("Authorization", "HaoChat-App " + token.accessToken()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/open/bot/text-messages")
                        .header("Authorization", "Bearer human-session-token")
                        .contentType("application/json")
                        .content("{\"targetType\":\"DIRECT\",\"targetId\":\"" + UUID.randomUUID()
                                + "\",\"idempotencyKey\":\"one\",\"content\":\"hello\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void botRequiresInstallationIsIdempotentAndStopsImmediatelyAfterRemovalWithoutAuditingContent() {
        OpenPlatformService.CreatedApplication created = createApp(actorA, List.of("bot.text.send"), 100, 100);
        UUID appId = created.application().id();
        service.bindBot(actorA, appId, "Build Bot", "bind");
        assertThatThrownBy(() -> service.sendBotText(machine(appId), "DIRECT", UUID.randomUUID(), "before",
                "should not leak", "not-installed"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_BOT_NOT_INSTALLED");

        OpenPlatformService.BotInstallation installation = service.installBot(actorA, appId, "DIRECT", adminA,
                "install");
        assertThat(service.botInstallations(actorA, appId)).extracting(OpenPlatformService.BotInstallation::id)
                .containsExactly(installation.id());
        service.bindBot(actorA, appId, "Renamed Build Bot", "rename-bot");
        assertThat(jdbc.queryForObject("SELECT display_name FROM users WHERE id = ?", String.class,
                installation.botUserId())).isEqualTo("[Bot] Renamed Build Bot");
        OpenPlatformService.BotMessageResult first = service.sendBotText(machine(appId), "DIRECT",
                installation.targetId(), "idem-1", "controlled bot text", "send-1");
        OpenPlatformService.BotMessageResult duplicate = service.sendBotText(machine(appId), "DIRECT",
                installation.targetId(), "idem-1", "controlled bot text", "send-2");
        assertThat(duplicate.messageId()).isEqualTo(first.messageId());
        assertThat(duplicate.duplicate()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM direct_messages WHERE id = ?", Integer.class,
                first.messageId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT display_name FROM users WHERE id = ?", String.class,
                installation.botUserId())).startsWith("[Bot] ");

        service.removeBot(actorA, appId, installation.id(), "remove");
        assertThatThrownBy(() -> service.sendBotText(machine(appId), "DIRECT", installation.targetId(), "idem-2",
                "after removal", "send-after-remove"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_BOT_NOT_INSTALLED");
        String audit = jdbc.queryForObject("SELECT string_agg(metadata::text, '') FROM open_platform_audit_events",
                String.class);
        assertThat(audit).doesNotContain("controlled bot text", "after removal", created.clientSecret());

        OpenPlatformService.CreatedApplication readOnly = createApp(actorA,
                List.of("webhook.delivery.read"), 100, 100);
        MachinePrincipal missingScope = machine(readOnly.application().id());
        assertThatThrownBy(() -> service.sendBotText(missingScope, "DIRECT", installation.targetId(), "scope",
                "no", "missing-scope"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_SCOPE_REQUIRED");
    }

    @Test
    void realLocalReceiverDrivesRetryDeadLetterAndSafeReplayWhileProductionPolicyDeniesLoopback() throws Exception {
        OpenPlatformService.CreatedApplication created = createApp(actorA, List.of("bot.text.send"), 100, 100);
        UUID appId = created.application().id();
        service.bindBot(actorA, appId, "Hook Bot", "bind-hook");
        OpenPlatformService.BotInstallation installation = service.installBot(actorA, appId, "DIRECT", adminA,
                "install-hook");
        OpenPlatformService.WebhookCreated webhook = service.createWebhook(actorA, appId, "message.bot.created",
                "https://1.1.1.1/haochat-hook", 2, "webhook-create");
        String storedSigningHash = jdbc.queryForObject("SELECT signing_secret_hash "
                + "FROM open_platform_webhook_subscriptions WHERE id = ?", String.class,
                webhook.subscription().id());
        assertThat(storedSigningHash).startsWith("$2").doesNotContain(webhook.signingSecret());
        assertThat(service.webhooks(actorA, appId).toString()).doesNotContain(webhook.signingSecret());
        assertThatThrownBy(() -> service.updateWebhook(actorB, appId, webhook.subscription().id(),
                "SUSPENDED", "cross-webhook"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_RESOURCE_NOT_FOUND");
        service.updateWebhook(actorA, appId, webhook.subscription().id(), "SUSPENDED", "suspend-webhook");
        service.updateWebhook(actorA, appId, webhook.subscription().id(), "ACTIVE", "activate-webhook");
        OpenPlatformService.WebhookCreated rotatedWebhook = service.rotateWebhookSecret(actorA, appId,
                webhook.subscription().id(), "rotate-webhook");
        assertThat(rotatedWebhook.signingSecret()).isNotEqualTo(webhook.signingSecret());
        assertThat(rotatedWebhook.subscription().signingSecretVersion()).isEqualTo(2);

        AtomicInteger calls = new AtomicInteger();
        AtomicBoolean succeed = new AtomicBoolean();
        AtomicReference<String> bodySeen = new AtomicReference<>();
        AtomicBoolean signatureVerified = new AtomicBoolean();
        receiver = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        receiver.createContext("/hook", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            bodySeen.set(new String(body, StandardCharsets.UTF_8));
            long timestamp = Long.parseLong(exchange.getRequestHeaders().getFirst("X-HaoChat-Timestamp"));
            String nonce = exchange.getRequestHeaders().getFirst("X-HaoChat-Nonce");
            String signature = exchange.getRequestHeaders().getFirst("X-HaoChat-Signature");
            signatureVerified.set(signer.verifyAndRemember(rotatedWebhook.signingSecret(), timestamp, nonce, body,
                    signature, Duration.ofMinutes(5)));
            int status = succeed.get() ? 204 : 503;
            calls.incrementAndGet();
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        receiver.start();
        String localEndpoint = "http://127.0.0.1:" + receiver.getAddress().getPort() + "/hook";
        jdbc.update("UPDATE open_platform_webhook_subscriptions SET endpoint_url = ? WHERE id = ?",
                localEndpoint, webhook.subscription().id());

        service.sendBotText(machine(appId), "DIRECT", installation.targetId(), "hook-message",
                "body must stay out of webhook", "send-hook");
        WebhookAddressPolicy testOnlyLoopbackPolicy = new WebhookAddressPolicy() {
            @Override public InetAddress[] validate(String endpointUrl) {
                return new InetAddress[] { InetAddress.getLoopbackAddress() };
            }
        };
        WebhookDispatcher dispatcher = new WebhookDispatcher(jdbc, testOnlyLoopbackPolicy, signer,
                new JdkWebhookTransport(), true, Duration.ofSeconds(2));
        assertThat(dispatcher.dispatchOne()).isTrue();
        jdbc.update("UPDATE open_platform_webhook_deliveries SET next_attempt_at = CURRENT_TIMESTAMP "
                + "WHERE status = 'PENDING'");
        assertThat(dispatcher.dispatchOne()).isTrue();
        UUID deadId = jdbc.queryForObject("SELECT id FROM open_platform_webhook_deliveries "
                + "WHERE status = 'DEAD_LETTER'", UUID.class);
        assertThat(calls).hasValue(2);
        assertThat(signatureVerified).isTrue();
        assertThat(bodySeen.get()).contains("message.bot.created", "senderType").doesNotContain(
                "body must stay out of webhook", created.clientSecret(), webhook.signingSecret(),
                rotatedWebhook.signingSecret());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM open_platform_webhook_attempts WHERE delivery_id = ?",
                Integer.class, deadId)).isEqualTo(2);

        succeed.set(true);
        jdbc.update("UPDATE open_platform_webhook_subscriptions SET endpoint_url = 'https://1.1.1.1/haochat-hook' "
                + "WHERE id = ?", webhook.subscription().id());
        OpenPlatformService.WebhookDelivery replay = service.replay(actorA, deadId, "manual-replay");
        assertThat(replay.replayOf()).isEqualTo(deadId);
        jdbc.update("UPDATE open_platform_webhook_subscriptions SET endpoint_url = ? WHERE id = ?",
                localEndpoint, webhook.subscription().id());
        assertThat(dispatcher.dispatchOne()).isTrue();
        assertThat(jdbc.queryForObject("SELECT status FROM open_platform_webhook_deliveries WHERE id = ?",
                String.class, replay.id())).isEqualTo("DELIVERED");
        assertThatThrownBy(() -> new WebhookAddressPolicy().validate(localEndpoint.replace("http:", "https:")))
                .isInstanceOf(OpenPlatformException.class);
        service.updateWebhook(actorA, appId, webhook.subscription().id(), "REVOKED", "revoke-webhook");
        assertThatThrownBy(() -> service.updateWebhook(actorA, appId, webhook.subscription().id(), "ACTIVE",
                "reactivate-webhook"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_WEBHOOK_REVOKED");
        assertThatThrownBy(() -> service.rotateWebhookSecret(actorA, appId, webhook.subscription().id(),
                "rotate-revoked-webhook"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_WEBHOOK_REVOKED");
    }

    private OpenPlatformService.CreatedApplication createApp(AuthPrincipal actor, List<String> scopes,
            int appLimit, int tenantLimit) {
        return service.createApplication(actor, "Enterprise App", scopes, List.of("127.0.0.1/32"),
                appLimit, tenantLimit, Instant.now().plus(Duration.ofDays(30)), "create-app");
    }

    private MachinePrincipal machine(UUID appId) {
        OpenPlatformService.ApplicationView app = service.applications(actorA).stream()
                .filter(value -> value.id().equals(appId)).findFirst().orElseThrow();
        return new MachinePrincipal(tenantA, appId, app.credentials().getFirst().id(), app.scopes(),
                app.displayName(), "127.0.0.1", app.appRateLimitPerMinute(), app.tenantRateLimitPerMinute());
    }
}
