package com.haochat.integration;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class JdkWebhookTransport implements WebhookTransport {
    private final HttpClient client;

    public JdkWebhookTransport() {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER).build());
    }

    JdkWebhookTransport(HttpClient client) {
        this.client = client;
    }

    @Override
    public Result send(URI endpoint, Map<String, String> headers, byte[] body, Duration timeout) {
        long started = System.nanoTime();
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(endpoint).timeout(timeout)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body));
            headers.forEach(builder::header);
            HttpResponse<InputStream> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream stream = response.body()) {
                stream.readNBytes(1025);
            }
            return new Result(response.statusCode(), null, elapsed(started));
        } catch (java.net.http.HttpTimeoutException exception) {
            return new Result(null, "WEBHOOK_TIMEOUT", elapsed(started));
        } catch (javax.net.ssl.SSLException exception) {
            return new Result(null, "WEBHOOK_TLS_FAILED", elapsed(started));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return new Result(null, "WEBHOOK_INTERRUPTED", elapsed(started));
        } catch (Exception exception) {
            return new Result(null, "WEBHOOK_CONNECTION_FAILED", elapsed(started));
        }
    }

    private long elapsed(long started) {
        return Duration.ofNanos(System.nanoTime() - started).toMillis();
    }
}
