package com.haochat.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class VerificationGatewayTest {
    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID challenge = UUID.randomUUID();
    private final String token = UUID.randomUUID().toString();
    private final String address = "https://gateway.invalid";
    private final ObjectMapper mapper = new ObjectMapper();
    private final CodeTransport reject = request -> { throw new AssertionError("unexpected delivery"); };

    @Test void invalidChannelsTargetsAndSecretsNeverReachTransport() {
        for (String endpoint : List.of("", "http://gateway.invalid", address + "?q", address + "#ref",
                address + ":0", "https://u@gateway.invalid")) {
            var gateway = new ConfigurableVerificationCodeDelivery(false, endpoint, address, token, mapper, reject);
            assertThat(gateway.deliver(tenant, user, challenge, "EMAIL", "a@example.invalid", "000001").delivered()).isFalse();
            assertThat(gateway.deliver(tenant, user, challenge, "UNKNOWN", "a@example.invalid", "000001").delivered()).isFalse();
        }
        for (String invalid : List.of("", "a".repeat(31), token + " ", "change-me".repeat(5))) {
            var gateway = new ConfigurableVerificationCodeDelivery(false, address, address, invalid, mapper, reject);
            assertThat(gateway.deliver(tenant, user, challenge, "PHONE", "00000000000", "000001").delivered()).isFalse();
            var device = new DeviceCodeGateway(false, address, invalid, mapper, reject);
            assertThat(device.deliver(tenant, user, challenge, "000001").delivered()).isFalse();
        }
    }

    @Test void sendsOncePerChannelAndPreservesExistingAcceptanceRange() {
        for (String channel : List.of("EMAIL", "PHONE")) {
            for (int status : List.of(200, 201, 202, 204, 299, 300, 302, 400, 429, 503, 0)) {
                var count = new AtomicInteger();
                var gateway = new ConfigurableVerificationCodeDelivery(false, address + "/EMAIL", address + "/PHONE",
                        token, mapper, request -> {
                            count.incrementAndGet();
                            assertThat(request.method()).isEqualTo("POST");
                            assertThat(request.uri().toString()).isEqualTo(address + "/" + channel);
                            assertThat(request.timeout()).contains(Duration.ofSeconds(8));
                            assertThat(request.headers().firstValue("Idempotency-Key")).contains(challenge.toString());
                            assertThat(request.headers().firstValue("Authorization")).contains("Bearer " + token);
                            if (status == 0) throw new HttpTimeoutException("fixture");
                            return status;
                        });
                String target = "EMAIL".equals(channel) ? "someone@example.invalid" : "00000000000";
                var result = gateway.deliver(tenant, user, challenge, channel, target, "000001");
                assertThat(result.delivered()).isEqualTo(status >= 200 && status < 300);
                assertThat(result.reviewCode()).isNull();
                assertThat(result.channelHint()).doesNotContain(target, token, "000001");
                assertThat(count.get()).isOne();
            }
        }
    }

    @Test void localReviewStaysLocal() {
        var gateway = new ConfigurableVerificationCodeDelivery(true, address, address, token, mapper, reject);
        assertThat(gateway.deliver(tenant, user, challenge, "EMAIL", "a@example.invalid", "000001").reviewCode())
                .isEqualTo("000001");
    }
}
