package com.haochat.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class DeviceCodeGatewayTest {
    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID challenge = UUID.randomUUID();
    private final String endpoint = "https://gateway.invalid/v1/device";
    private final String token = UUID.randomUUID().toString();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void sendsOnlyScopedContractOnceAndNeverReturnsCode() {
        AtomicInteger calls = new AtomicInteger();
        var gateway = new DeviceCodeGateway(false, endpoint, token, mapper, request -> {
            calls.incrementAndGet();
            assertThat(request.method()).isEqualTo("POST");
            assertThat(request.uri().toString()).isEqualTo(endpoint);
            assertThat(request.timeout()).contains(Duration.ofSeconds(8));
            assertThat(request.headers().firstValue("Authorization")).contains("Bearer " + token);
            assertThat(request.headers().firstValue("Idempotency-Key")).contains(challenge.toString());
            var body = HttpResponse.BodySubscribers.ofByteArray();
            request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
                public void onSubscribe(Flow.Subscription subscription) { body.onSubscribe(subscription); }
                public void onNext(ByteBuffer buffer) { body.onNext(List.of(buffer)); }
                public void onError(Throwable error) { body.onError(error); }
                public void onComplete() { body.onComplete(); }
            });
            var payload = mapper.readTree(body.getBody().toCompletableFuture().join());
            assertThat(payload.size()).isEqualTo(7);
            assertThat(payload.get("version").asInt()).isEqualTo(1);
            assertThat(payload.get("tenantId").asString()).isEqualTo(tenant.toString());
            assertThat(payload.get("userId").asString()).isEqualTo(user.toString());
            assertThat(payload.get("challengeId").asString()).isEqualTo(challenge.toString());
            assertThat(payload.get("purpose").asString()).isEqualTo("DEVICE_VERIFICATION");
            assertThat(payload.get("code").asString()).isEqualTo("012345");
            assertThat(payload.get("expiresInSeconds").asInt()).isEqualTo(600);
            return 202;
        });
        var result = gateway.deliver(tenant, user, challenge, "012345");
        assertThat(calls.get()).isOne();
        assertThat(result.delivered()).isTrue();
        assertThat(result.reviewCode()).isNull();
    }

    @Test
    void invalidConfigurationAndReviewNeverSend() {
        CodeTransport reject = request -> { throw new AssertionError(); };
        for (String url : List.of("", "http://gateway.invalid", "https://user@gateway.invalid",
                endpoint + "?query", endpoint + "#fragment", "bad url")) {
            var result = new DeviceCodeGateway(false, url, token, mapper, reject)
                    .deliver(tenant, user, challenge, "012345");
            assertThat(result.delivered()).isFalse();
            assertThat(result.reviewCode()).isNull();
        }
        assertThat(new DeviceCodeGateway(false, endpoint, " ", mapper, reject)
                .deliver(tenant, user, challenge, "012345").delivered()).isFalse();
        assertThat(new DeviceCodeGateway(true, endpoint, token, mapper, reject)
                .deliver(tenant, user, challenge, "012345").reviewCode()).isEqualTo("012345");
    }

    @Test
    void handlesOnlyExplicitAcceptanceAndDoesNotRetryOnTimeout() {
        for (int status : List.of(200, 204, 201, 302, 401, 429, 503)) {
            var result = new DeviceCodeGateway(false, endpoint, token, mapper, request -> status)
                    .deliver(tenant, user, challenge, "012345");
            assertThat(result.delivered()).isEqualTo(status == 200 || status == 204);
            assertThat(result.reviewCode()).isNull();
        }
        AtomicInteger calls = new AtomicInteger();
        var gateway = new DeviceCodeGateway(false, endpoint, token, mapper, request -> {
            calls.incrementAndGet();
            throw new HttpTimeoutException("timeout");
        });
        assertThat(gateway.deliver(tenant, user, challenge, "012345").delivered()).isFalse();
        assertThat(calls.get()).isOne();
    }

    @Test
    void restoresInterruptedStatus() {
        var gateway = new DeviceCodeGateway(false, endpoint, token, mapper, request -> {
            throw new InterruptedException();
        });
        try {
            assertThat(gateway.deliver(tenant, user, challenge, "012345").delivered()).isFalse();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }
}
