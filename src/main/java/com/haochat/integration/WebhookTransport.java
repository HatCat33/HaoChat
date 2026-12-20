package com.haochat.integration;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

public interface WebhookTransport {
    Result send(URI endpoint, Map<String, String> headers, byte[] body, Duration timeout);

    record Result(Integer statusCode, String failureCode, long durationMillis) {
        public boolean success() {
            return failureCode == null && statusCode != null && statusCode >= 200 && statusCode < 300;
        }
    }
}
