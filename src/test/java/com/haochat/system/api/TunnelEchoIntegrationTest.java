package com.haochat.system.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "management.health.redis.enabled=false", "haochat.environment=test",
        "haochat.test-tunnel.enabled=true", "haochat.identity.bootstrap-enabled=false",
        "haochat.security.rate-limit.enabled=true", "haochat.security.rate-limit.backend=memory"})
@ActiveProfiles("test")
class TunnelEchoIntegrationTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @LocalServerPort int port;

    private void checkLocalRelay() throws Exception {
        Process relay = new ProcessBuilder("node", "tools/local/tunnel/spring-check.mjs", Integer.toString(port))
                .redirectErrorStream(true).start();
        try {
            assertThat(relay.waitFor(45, TimeUnit.SECONDS)).as("relay completed").isTrue();
            assertThat(relay.exitValue()).as("relay exit").isZero();
            assertThat(relay.inputReader().readLine()).isEqualTo("Spring relay loopback PASS");
        } finally {
            if (relay.isAlive()) relay.destroyForcibly();
        }
    }

    @Test void optInMarkerAndMobileEchoHaveTheSameAnonymousContract() throws Exception {
        if (Boolean.getBoolean("haochat.test.localRelay")) checkLocalRelay();
        try (HttpClient client = HttpClient.newHttpClient()) {
            for (boolean marker : new boolean[]{true, false}) {
                String id = UUID.randomUUID().toString();
                String body = "{\"message\":\"" + id + "\"}";
                var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/system/echo"))
                        .timeout(Duration.ofSeconds(8)).header("Content-Type", "application/json")
                        .header("X-Request-Id", id).POST(HttpRequest.BodyPublishers.ofString(body));
                if (marker) builder.header("X-HaoChat-Tunnel-Check", "mobile-test-v1");
                var response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(response.headers().firstValue("X-Request-Id")).contains(id);
                assertThat(response.body()).isEqualTo(body);
                assertThat(response.headers().firstValue("X-HaoChat-Tunnel-Check").orElse(""))
                        .isEqualTo(marker ? "mobile-test-v1" : "");
            }
        }
    }
}
