package com.haochat.identity;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@FunctionalInterface
interface CodeTransport {
    int send(HttpRequest request) throws IOException, InterruptedException;

    static CodeTransport http() {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        return request -> client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
