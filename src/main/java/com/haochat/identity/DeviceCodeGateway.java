package com.haochat.identity;

import com.haochat.identity.api.DeviceChallengeDelivery;
import com.haochat.shared.api.DeliverySettings;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
final class DeviceCodeGateway implements DeviceChallengeDelivery {
    private final boolean local;
    private final String endpoint;
    private final String token;
    private final ObjectMapper mapper;
    private final CodeTransport transport;

    @Autowired
    DeviceCodeGateway(@Value("${haochat.identity.local-review-device-code-enabled:false}") boolean local,
            @Value("${haochat.identity.device-code-webhook-url:}") String endpoint,
            @Value("${haochat.identity.device-code-webhook-token:}") String token, ObjectMapper mapper) {
        this(local, endpoint, token, mapper, CodeTransport.http());
    }

    DeviceCodeGateway(boolean local, String endpoint, String token, ObjectMapper mapper, CodeTransport transport) {
        this.local = local;
        this.endpoint = endpoint;
        this.token = token;
        this.mapper = mapper;
        this.transport = transport;
    }

    @Override
    public DeliveryResult deliver(UUID tenantId, UUID userId, UUID challengeId, String verificationCode) {
        if (local || endpoint.isBlank() || token.isBlank()) {
            return new UnavailableDeviceChallengeDelivery(local).deliver(tenantId, userId, challengeId, verificationCode);
        }
        DeliveryResult unavailable = new DeliveryResult(false, "已验证渠道暂不可用", null);
        try {
            if (!DeliverySettings.validAddress(endpoint) || !DeliverySettings.validToken(token)) return unavailable;
            URI uri = URI.create(endpoint);
            byte[] payload = mapper.writeValueAsBytes(Map.of(
                    "version", 1, "purpose", "DEVICE_VERIFICATION", "tenantId", tenantId,
                    "userId", userId, "challengeId", challengeId, "code", verificationCode, "expiresInSeconds", 600));
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json").header("Authorization", "Bearer " + token)
                    .header("Idempotency-Key", challengeId.toString())
                    .POST(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
            int status = transport.send(request);
            return switch (status) {
                case 200, 202, 204 -> new DeliveryResult(true, "企业已验证渠道", null);
                default -> unavailable;
            };
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return unavailable;
        } catch (IOException | IllegalArgumentException failure) {
            return unavailable;
        }
    }
}
