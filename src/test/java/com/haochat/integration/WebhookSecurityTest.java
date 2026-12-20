package com.haochat.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WebhookSecurityTest {
    private static final String KEY = "0123456789abcdef0123456789abcdef";

    @Test
    void signatureVectorRejectsTamperingExpiredTimestampAndNonceReplay() {
        Instant now = Instant.parse("2026-12-16T01:00:00Z");
        WebhookSigner signer = new WebhookSigner(KEY, Clock.fixed(now, ZoneOffset.UTC));
        byte[] body = "{\"eventId\":\"evt-1\"}".getBytes(StandardCharsets.UTF_8);
        long timestamp = now.getEpochSecond();
        String nonce = "nonce-0123456789abcdef";
        String signature = signer.sign("receiver-secret", timestamp, nonce, body);

        assertThat(signature).isEqualTo(
                "v1=5405fb10e9e1463c7d608813c18f83bb1331db0eff7558d8c3cddb9cc308b3a4");
        assertThat(signer.verifyAndRemember("receiver-secret", timestamp, nonce, body, signature,
                Duration.ofMinutes(5))).isTrue();
        assertThat(signer.verifyAndRemember("receiver-secret", timestamp, nonce, body, signature,
                Duration.ofMinutes(5))).as("nonce replay").isFalse();
        assertThat(signer.verifyAndRemember("receiver-secret", timestamp, "nonce-fedcba9876543210",
                "tampered".getBytes(StandardCharsets.UTF_8), signature, Duration.ofMinutes(5))).isFalse();
        assertThat(signer.verifyAndRemember("receiver-secret", timestamp - 301, "nonce-expired-0123456", body,
                signer.sign("receiver-secret", timestamp - 301, "nonce-expired-0123456", body),
                Duration.ofMinutes(5))).isFalse();
    }

    @Test
    void ssrfPolicyRejectsNonHttpsAndEveryPrivateNetworkClass() {
        WebhookAddressPolicy policy = new WebhookAddressPolicy();
        assertThatThrownBy(() -> policy.validate("http://1.1.1.1/hook"))
                .isInstanceOf(OpenPlatformException.class)
                .extracting(exception -> ((OpenPlatformException) exception).code())
                .isEqualTo("OPEN_PLATFORM_WEBHOOK_ENDPOINT_REJECTED");
        for (String endpoint : new String[] {
                "https://127.0.0.1/hook", "https://10.0.0.1/hook", "https://172.16.0.1/hook",
                "https://192.168.1.1/hook", "https://169.254.1.1/hook", "https://100.64.0.1/hook",
                "https://[::1]/hook", "https://[fc00::1]/hook"
        }) {
            assertThatThrownBy(() -> policy.validate(endpoint)).as(endpoint)
                    .isInstanceOf(OpenPlatformException.class);
        }
        assertThat(policy.validate("https://1.1.1.1/hook")).isNotEmpty();
    }

    @Test
    void derivedSigningSecretIsStableBySubscriptionAndVersionButNeverStoredInput() {
        WebhookSigner signer = new WebhookSigner(KEY, Clock.systemUTC());
        UUID subscription = UUID.fromString("11111111-2222-3333-4444-555555555555");
        assertThat(signer.deriveSecret(subscription, 1)).hasSizeGreaterThan(40)
                .isEqualTo(signer.deriveSecret(subscription, 1));
        assertThat(signer.deriveSecret(subscription, 2)).isNotEqualTo(signer.deriveSecret(subscription, 1));
    }
}
