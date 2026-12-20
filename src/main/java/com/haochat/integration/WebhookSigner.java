package com.haochat.integration;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class WebhookSigner {
    private final byte[] masterKey;
    private final Clock clock;
    private final Map<String, Instant> acceptedNonces = new ConcurrentHashMap<>();

    @Autowired
    public WebhookSigner(@Value("${haochat.open-platform.webhooks.signing-master-key:}") String masterKey) {
        this(masterKey, Clock.systemUTC());
    }

    WebhookSigner(String masterKey, Clock clock) {
        this.masterKey = masterKey.getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
    }

    public String deriveSecret(UUID subscriptionId, int version) {
        requireConfigured();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                hmac(masterKey, subscriptionId + ":" + version));
    }

    public String sign(String secret, long timestamp, String nonce, byte[] body) {
        String prefix = timestamp + "." + nonce + ".";
        byte[] prefixBytes = prefix.getBytes(StandardCharsets.UTF_8);
        byte[] canonical = new byte[prefixBytes.length + body.length];
        System.arraycopy(prefixBytes, 0, canonical, 0, prefixBytes.length);
        System.arraycopy(body, 0, canonical, prefixBytes.length, body.length);
        return "v1=" + java.util.HexFormat.of().formatHex(hmac(secret.getBytes(StandardCharsets.UTF_8), canonical));
    }

    public boolean verifyAndRemember(String secret, long timestamp, String nonce, byte[] body, String signature,
            Duration tolerance) {
        Instant now = clock.instant();
        Instant signedAt;
        try {
            signedAt = Instant.ofEpochSecond(timestamp);
        } catch (RuntimeException exception) {
            return false;
        }
        if (Duration.between(signedAt, now).abs().compareTo(tolerance) > 0 || nonce == null || nonce.length() < 16) {
            return false;
        }
        String expected = sign(secret, timestamp, nonce, body);
        if (!OpenPlatformSecrets.constantTimeEquals(expected, signature == null ? "" : signature)) return false;
        acceptedNonces.entrySet().removeIf(entry -> entry.getValue().isBefore(now.minus(tolerance)));
        return acceptedNonces.putIfAbsent(nonce, signedAt) == null;
    }

    public boolean configured() {
        return masterKey.length >= 32;
    }

    private void requireConfigured() {
        if (!configured()) {
            throw new OpenPlatformException(503, "OPEN_PLATFORM_SIGNING_KEY_UNAVAILABLE",
                    "Webhook 签名主密钥未配置或长度不足");
        }
    }

    private byte[] hmac(byte[] key, String value) {
        return hmac(key, value.getBytes(StandardCharsets.UTF_8));
    }

    private byte[] hmac(byte[] key, byte[] value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(value);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", exception);
        }
    }
}
