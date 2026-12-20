package com.haochat.system.operations;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Adds bounded subsystem metrics without recording paths, identities, filenames, or request content. */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
@ConditionalOnBean(MeterRegistry.class)
public final class OperationalRequestMetricsFilter extends OncePerRequestFilter {
    private final MeterRegistry registry;

    public OperationalRequestMetricsFilter(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String subsystem = subsystem(request.getRequestURI());
        Timer.Sample sample = Timer.start(registry);
        try {
            filterChain.doFilter(request, response);
        } finally {
            String outcome = response.getStatus() >= 500 ? "server_error"
                    : response.getStatus() >= 400 ? "client_error" : "success";
            sample.stop(Timer.builder("haochat.api.latency")
                    .description("HaoChat API latency by bounded subsystem and outcome")
                    .tag("subsystem", subsystem).tag("outcome", outcome).register(registry));
            if (!"success".equals(outcome)) {
                Counter.builder("haochat.api.errors").description("HaoChat API errors by bounded subsystem")
                        .tag("subsystem", subsystem).tag("outcome", outcome).register(registry).increment();
            }
        }
    }

    static String subsystem(String uri) {
        if (uri == null) return "other";
        if (uri.startsWith("/api/v1/files") || uri.startsWith("/api/v1/documents")) return "file_document";
        if (uri.startsWith("/api/v1/rtc")) return "rtc_meeting";
        if (uri.startsWith("/api/v1/open-platform")) return "open_platform";
        if (uri.startsWith("/api/v1/messages") || uri.startsWith("/api/v1/conversations")
                || uri.startsWith("/api/v1/groups")) return "messaging";
        if (uri.startsWith("/api/v1/identity")) return "identity";
        if (uri.startsWith("/actuator")) return "management";
        return uri.startsWith("/api/") ? "other_api" : "web";
    }
}
