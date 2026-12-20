package com.haochat.security;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.ApiError;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Component
public class ApiRateLimitFilter extends OncePerRequestFilter {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiRateLimitFilter.class);
    private static final DefaultRedisScript<Long> INCREMENT_SCRIPT = new DefaultRedisScript<>("""
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            return current
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final String backend;
    private final boolean enabled;
    private final ConcurrentHashMap<String, Window> localWindows = new ConcurrentHashMap<>();
    private volatile Instant redisUnavailableUntil = Instant.EPOCH;

    public ApiRateLimitFilter(StringRedisTemplate redis, ObjectMapper objectMapper,
            @Value("${haochat.security.rate-limit.backend:redis}") String backend,
            @Value("${haochat.security.rate-limit.enabled:true}") boolean enabled) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.backend = backend;
        this.enabled = enabled;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !enabled || rule(request) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Rule rule = rule(request);
        String subject = subject(request);
        long bucket = Instant.now().getEpochSecond() / rule.seconds();
        String key = "haochat:rate:" + rule.name() + ":" + subject + ":" + bucket;
        long count = increment(key, rule.seconds());
        response.setHeader("X-RateLimit-Limit", Integer.toString(rule.limit()));
        if (count > rule.limit()) {
            response.setStatus(429);
            response.setHeader("Retry-After", Long.toString(rule.seconds()));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            String requestId = (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
            objectMapper.writeValue(response.getOutputStream(), new ApiError("RATE_LIMITED",
                    "请求过于频繁，请稍后重试", requestId, Instant.now(), List.of()));
            return;
        }
        chain.doFilter(request, response);
    }

    private long increment(String key, int seconds) {
        if (!"memory".equalsIgnoreCase(backend) && Instant.now().isAfter(redisUnavailableUntil)) {
            try {
                Long count = redis.execute(INCREMENT_SCRIPT, List.of(key), Integer.toString(seconds));
                if (count != null) return count;
            } catch (RedisConnectionFailureException exception) {
                redisUnavailableUntil = Instant.now().plusSeconds(30);
                LOGGER.warn("Distributed rate limiter unavailable; using bounded local fallback for 30 seconds");
            } catch (RuntimeException exception) {
                redisUnavailableUntil = Instant.now().plusSeconds(30);
                LOGGER.warn("Distributed rate limiter failed; using bounded local fallback for 30 seconds: {}",
                        exception.getClass().getSimpleName());
            }
        }
        Instant now = Instant.now();
        Window window = localWindows.compute(key, (ignored, current) -> current == null || now.isAfter(current.expiresAt())
                ? new Window(new AtomicInteger(1), now.plusSeconds(seconds))
                : new Window(new AtomicInteger(current.count().incrementAndGet()), current.expiresAt()));
        if (localWindows.size() > 20_000) {
            localWindows.entrySet().removeIf(entry -> now.isAfter(entry.getValue().expiresAt()));
        }
        return window.count().get();
    }

    private String subject(HttpServletRequest request) {
        AuthPrincipal principal = (AuthPrincipal) request.getAttribute(AuthContext.PRINCIPAL_ATTRIBUTE);
        if (principal != null) return principal.tenantId() + ":" + principal.userId();
        String address = request.getRemoteAddr();
        return Integer.toHexString(address.toLowerCase(Locale.ROOT).hashCode());
    }

    private Rule rule(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI();
        if ("POST".equals(method) && path.matches("/api/v[12]/groups/[^/]+/polls"))
            return new Rule("group-poll-create", 20, 60);
        if ("POST".equals(method) && path.equals("/api/v1/identity/bootstrap")) return new Rule("bootstrap", 3, 300);
        if ("POST".equals(method) && path.equals("/api/v1/identity/login")) return new Rule("login", 10, 60);
        if ("POST".equals(method) && path.equals("/api/v1/identity/refresh")) return new Rule("refresh", 30, 60);
        if ("POST".equals(method) && path.startsWith("/api/v1/identity/device-challenges"))
            return new Rule("device-challenge", 8, 60);
        if ("POST".equals(method) && path.startsWith("/api/v1/identity/verification-logins"))
            return new Rule("verification-login", 6, 60);
        if ("POST".equals(method) && path.matches("/api/v1/identity/invitations/[^/]+/accept"))
            return new Rule("invitation-accept", 6, 60);
        if ("POST".equals(method) && (path.equals("/api/v1/files") || path.matches("/api/v1/files/[^/]+/versions")))
            return new Rule("file-upload", 20, 60);
        if ("GET".equals(method) && path.contains("/search")) return new Rule("search", 60, 60);
        if ("POST".equals(method) && path.equals("/api/v1/attendance/reports/export"))
            return new Rule("report-export", 10, 60);
        if ("POST".equals(method) && path.equals("/api/v1/admin/operations/risk-alerts/scan"))
            return new Rule("risk-scan", 6, 60);
        if ("GET".equals(method) && (path.equals("/api/v1/admin/platform/mobile-summary")
                || path.equals("/api/v1/admin/operations/mobile-summary")))
            return new Rule("mobile-admin-summary", 30, 60);
        return null;
    }

    private record Rule(String name, int limit, int seconds) { }
    private record Window(AtomicInteger count, Instant expiresAt) { }
}
