package com.haochat.integration;

import com.haochat.shared.api.ApiError;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnBean(OpenPlatformService.class)
public class OpenPlatformMachineAuthFilter extends OncePerRequestFilter {
    private static final String PREFIX = "HaoChat-App ";
    private final OpenPlatformService service;
    private final ObjectMapper json;

    public OpenPlatformMachineAuthFilter(OpenPlatformService service, ObjectMapper json) {
        this.service = service;
        this.json = json;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        return authorization == null || !authorization.startsWith(PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            String token = request.getHeader("Authorization").substring(PREFIX.length()).trim();
            String requestId = (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
            MachinePrincipal principal = service.resolveToken(token, request.getRemoteAddr(), requestId);
            OpenPlatformService.RateLimitDecision limit = service.consumeRateLimit(principal);
            response.setHeader("X-RateLimit-App-Limit", Integer.toString(limit.appLimit()));
            response.setHeader("X-RateLimit-Tenant-Limit", Integer.toString(limit.tenantLimit()));
            if (!limit.allowed()) {
                response.setHeader("Retry-After", Integer.toString(limit.retryAfterSeconds()));
                writeError(response, 429, "OPEN_PLATFORM_RATE_LIMITED", "应用或租户请求超过限流阈值", requestId);
                return;
            }
            request.setAttribute(MachineContext.PRINCIPAL_ATTRIBUTE, principal);
            var authorities = principal.scopes().stream()
                    .map(scope -> new SimpleGrantedAuthority("SCOPE_" + scope)).toList();
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(principal, null, authorities));
            chain.doFilter(request, response);
        } catch (OpenPlatformException exception) {
            writeError(response, exception.status(), exception.code(), exception.getMessage(),
                    (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void writeError(HttpServletResponse response, int status, String code, String message, String requestId)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        json.writeValue(response.getOutputStream(), new ApiError(code, message, requestId, Instant.now(), List.of()));
    }
}
