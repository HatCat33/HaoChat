package com.haochat.identity;

import com.haochat.identity.api.VerificationCodeDelivery;
import com.haochat.shared.api.DeliverySettings;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
final class ConfigurableVerificationCodeDelivery implements VerificationCodeDelivery {
    private final boolean localReviewEnabled;
    private final String emailEndpoint;
    private final String phoneEndpoint;
    private final String bearerToken;
    private final ObjectMapper objectMapper;
    private final CodeTransport transport;

    @org.springframework.beans.factory.annotation.Autowired

    ConfigurableVerificationCodeDelivery(
            @Value("${haochat.identity.verification.local-review-enabled:false}") boolean localReviewEnabled,
            @Value("${haochat.identity.verification.email-webhook-url:}") String emailEndpoint,
            @Value("${haochat.identity.verification.phone-webhook-url:}") String phoneEndpoint,
            @Value("${haochat.identity.verification.webhook-bearer-token:}") String bearerToken,
            ObjectMapper objectMapper) {
        this(localReviewEnabled, emailEndpoint, phoneEndpoint, bearerToken, objectMapper, CodeTransport.http());
    }

    ConfigurableVerificationCodeDelivery(boolean localReviewEnabled, String emailEndpoint, String phoneEndpoint,
            String bearerToken, ObjectMapper objectMapper, CodeTransport transport) {
        this.transport = transport;
        this.localReviewEnabled = localReviewEnabled;
        this.emailEndpoint = emailEndpoint;
        this.phoneEndpoint = phoneEndpoint;
        this.bearerToken = bearerToken;
        this.objectMapper = objectMapper;
    }

    @Override
    public DeliveryResult deliver(UUID tenantId, UUID userId, UUID challengeId, String channel, String destination,
            String verificationCode) {
        if (!("EMAIL".equals(channel) || "PHONE".equals(channel)) || destination == null || destination.isBlank()) {
            return new DeliveryResult(false, "未指定有效投递渠道", null);
        }
        if (localReviewEnabled) {
            return new DeliveryResult(true, mask(channel, destination) + "（本地开发投递）", verificationCode);
        }
        String endpoint = "EMAIL".equals(channel) ? emailEndpoint : phoneEndpoint;
        if (!DeliverySettings.validAddress(endpoint) || !DeliverySettings.validToken(bearerToken)) {
            return new DeliveryResult(false, mask(channel, destination) + "（未配置投递服务）", null);
        }
        try {
            byte[] body = objectMapper.writeValueAsBytes(java.util.Map.of(
                    "tenantId", tenantId, "userId", userId, "challengeId", challengeId,
                    "channel", channel, "destination", destination, "code", verificationCode,
                    "expiresInSeconds", 600));
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json").header("Authorization", "Bearer " + bearerToken)
                    .header("Idempotency-Key", challengeId.toString())
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
            int status = transport.send(request);
            return new DeliveryResult(status >= 200 && status < 300, mask(channel, destination), null);
        } catch (IOException | InterruptedException | IllegalArgumentException exception) {
            if (exception instanceof InterruptedException) Thread.currentThread().interrupt();
            return new DeliveryResult(false, mask(channel, destination) + "（投递暂不可用）", null);
        }
    }

    static String mask(String channel, String destination) {
        if (destination == null || destination.isBlank()) return "目标地址";
        if ("EMAIL".equals(channel)) {
            int at = destination.indexOf('@');
            if (at <= 1) return "***" + (at >= 0 ? destination.substring(at) : "");
            return destination.substring(0, 1) + "***" + destination.substring(at);
        }
        String digits = destination.replaceAll("\\s+", "");
        return digits.length() <= 4 ? "****" : "***" + digits.substring(digits.length() - 4);
    }
}
