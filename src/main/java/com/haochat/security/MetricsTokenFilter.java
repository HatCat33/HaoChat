package com.haochat.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Protects the Prometheus scrape endpoint without reusing human or machine credentials. */
@Component
public final class MetricsTokenFilter extends OncePerRequestFilter {
    private final byte[] expected;

    public MetricsTokenFilter(@Value("${haochat.metrics.token:}") String token) {
        this.expected = token == null ? new byte[0] : token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"/actuator/prometheus".equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String supplied = request.getHeader("Authorization");
        byte[] candidate = supplied != null && supplied.startsWith("Bearer ")
                ? supplied.substring(7).getBytes(StandardCharsets.UTF_8) : new byte[0];
        if (expected.length < 32 || !MessageDigest.isEqual(expected, candidate)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        filterChain.doFilter(request, response);
    }
}
