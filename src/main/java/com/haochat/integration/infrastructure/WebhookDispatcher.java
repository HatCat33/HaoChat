package com.haochat.integration.infrastructure;

import com.haochat.integration.OpenPlatformException;
import com.haochat.integration.OpenPlatformSecrets;
import com.haochat.integration.WebhookAddressPolicy;
import com.haochat.integration.WebhookSigner;
import com.haochat.integration.WebhookTransport;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class WebhookDispatcher {
    private final JdbcTemplate jdbc;
    private final WebhookAddressPolicy addressPolicy;
    private final WebhookSigner signer;
    private final WebhookTransport transport;
    private final boolean enabled;
    private final Duration timeout;

    public WebhookDispatcher(JdbcTemplate jdbc, WebhookAddressPolicy addressPolicy, WebhookSigner signer,
            WebhookTransport transport,
            @Value("${haochat.open-platform.webhooks.enabled:false}") boolean enabled,
            @Value("${haochat.open-platform.webhooks.timeout:PT5S}") Duration timeout) {
        this.jdbc = jdbc;
        this.addressPolicy = addressPolicy;
        this.signer = signer;
        this.transport = transport;
        this.enabled = enabled;
        this.timeout = timeout.compareTo(Duration.ofSeconds(10)) > 0 ? Duration.ofSeconds(10) : timeout;
    }

    @Scheduled(fixedDelayString = "${haochat.open-platform.webhooks.poll-delay:1000}")
    public void scheduledDispatch() {
        if (!enabled) return;
        for (int index = 0; index < 25 && dispatchOne(); index++) {
            // bounded batch
        }
    }

    @Transactional
    public boolean dispatchOne() {
        List<Map<String, Object>> claimed = jdbc.queryForList("""
                UPDATE open_platform_webhook_deliveries SET status = 'DELIVERING'
                WHERE id = (
                    SELECT id FROM open_platform_webhook_deliveries
                    WHERE status = 'PENDING' AND next_attempt_at <= CURRENT_TIMESTAMP
                    ORDER BY next_attempt_at, created_at
                    FOR UPDATE SKIP LOCKED LIMIT 1
                )
                RETURNING *
                """);
        if (claimed.isEmpty()) return false;
        Map<String, Object> delivery = claimed.getFirst();
        UUID deliveryId = (UUID) delivery.get("id");
        UUID tenantId = (UUID) delivery.get("tenant_id");
        UUID subscriptionId = (UUID) delivery.get("subscription_id");
        List<Map<String, Object>> subscriptions = jdbc.queryForList("""
                SELECT endpoint_url, signing_secret_version, max_attempts, status
                FROM open_platform_webhook_subscriptions
                WHERE tenant_id = ? AND id = ?
                """, tenantId, subscriptionId);
        if (subscriptions.size() != 1 || !"ACTIVE".equals(subscriptions.getFirst().get("status"))) {
            finishFailure(delivery, null, "WEBHOOK_SUBSCRIPTION_INACTIVE", 0,
                    subscriptions.isEmpty() ? 1 : (Integer) subscriptions.getFirst().get("max_attempts"));
            return true;
        }
        Map<String, Object> subscription = subscriptions.getFirst();
        String endpoint = String.valueOf(subscription.get("endpoint_url"));
        int maxAttempts = (Integer) subscription.get("max_attempts");
        try {
            addressPolicy.validate(endpoint); // Re-resolve before every attempt to constrain DNS rebinding.
        } catch (OpenPlatformException exception) {
            finishFailure(delivery, null, "WEBHOOK_SSRF_DENIED", 0, maxAttempts);
            return true;
        }
        byte[] body = String.valueOf(delivery.get("envelope")).getBytes(StandardCharsets.UTF_8);
        long timestamp = Instant.now().getEpochSecond();
        String nonce = OpenPlatformSecrets.randomSecret(18);
        String secret = signer.deriveSecret(subscriptionId, (Integer) subscription.get("signing_secret_version"));
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("X-HaoChat-Signature-Version", "v1");
        headers.put("X-HaoChat-Timestamp", Long.toString(timestamp));
        headers.put("X-HaoChat-Nonce", nonce);
        headers.put("X-HaoChat-Signature", signer.sign(secret, timestamp, nonce, body));
        headers.put("Idempotency-Key", String.valueOf(delivery.get("idempotency_key")));
        headers.put("X-Request-Id", deliveryId.toString());
        WebhookTransport.Result result = transport.send(URI.create(endpoint), headers, body, timeout);
        if (result.success()) {
            int attemptNo = ((Integer) delivery.get("attempt_count")) + 1;
            insertAttempt(tenantId, deliveryId, attemptNo, result.statusCode(), null, result.durationMillis());
            jdbc.update("""
                    UPDATE open_platform_webhook_deliveries
                    SET status = 'DELIVERED', attempt_count = ?, completed_at = CURRENT_TIMESTAMP,
                        last_failure_code = NULL
                    WHERE tenant_id = ? AND id = ?
                    """, attemptNo, tenantId, deliveryId);
        } else {
            String code = result.failureCode() != null ? result.failureCode()
                    : "WEBHOOK_HTTP_" + result.statusCode();
            finishFailure(delivery, result.statusCode(), code, result.durationMillis(), maxAttempts);
        }
        return true;
    }

    private void finishFailure(Map<String, Object> delivery, Integer status, String code, long duration,
            int maxAttempts) {
        UUID tenantId = (UUID) delivery.get("tenant_id");
        UUID deliveryId = (UUID) delivery.get("id");
        int attemptNo = ((Integer) delivery.get("attempt_count")) + 1;
        insertAttempt(tenantId, deliveryId, attemptNo, status, code, duration);
        if (attemptNo >= maxAttempts) {
            jdbc.update("""
                    UPDATE open_platform_webhook_deliveries
                    SET status = 'DEAD_LETTER', attempt_count = ?, last_failure_code = ?,
                        completed_at = CURRENT_TIMESTAMP
                    WHERE tenant_id = ? AND id = ?
                    """, attemptNo, code, tenantId, deliveryId);
        } else {
            long backoffSeconds = Math.min(300, 1L << Math.min(attemptNo - 1, 8));
            jdbc.update("""
                    UPDATE open_platform_webhook_deliveries
                    SET status = 'PENDING', attempt_count = ?, last_failure_code = ?,
                        next_attempt_at = CURRENT_TIMESTAMP + (? * INTERVAL '1 second')
                    WHERE tenant_id = ? AND id = ?
                    """, attemptNo, code, backoffSeconds, tenantId, deliveryId);
        }
    }

    private void insertAttempt(UUID tenantId, UUID deliveryId, int attemptNo, Integer httpStatus,
            String failureCode, long duration) {
        jdbc.update("""
                INSERT INTO open_platform_webhook_attempts
                    (id, tenant_id, delivery_id, attempt_no, completed_at, http_status, failure_code, duration_ms)
                VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, ?, ?, ?)
                """, UUID.randomUUID(), tenantId, deliveryId, attemptNo, httpStatus, failureCode, duration);
    }
}
