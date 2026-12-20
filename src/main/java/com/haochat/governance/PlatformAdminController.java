package com.haochat.governance;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin/platform")
public class PlatformAdminController {
    private final GovernanceService service;
    public PlatformAdminController(GovernanceService service) { this.service = service; }
    @GetMapping("/dashboard") GovernanceService.Dashboard dashboard(HttpServletRequest request) { return service.platformDashboard(actor(request)); }
    @GetMapping("/tenants") List<GovernanceService.TenantSummary> tenants(HttpServletRequest request) { return service.tenants(actor(request)); }
    @GetMapping("/governance-users") List<GovernanceService.GovernanceUser> users(@RequestParam(required=false) UUID tenantId, HttpServletRequest request) { return service.governanceUsers(actor(request), tenantId); }
    @PutMapping("/governance-users/{userId}/roles/{role}") GovernanceService.GovernanceUser grantRole(@PathVariable UUID userId, @PathVariable String role, @Valid @RequestBody RoleChange body, HttpServletRequest request) { return service.grantRole(actor(request), userId, role, body.reason(), body.expiresAt(), body.confirmation(), requestId(request)); }
    @org.springframework.web.bind.annotation.DeleteMapping("/governance-users/{userId}/roles/{role}") GovernanceService.GovernanceUser revokeRole(@PathVariable UUID userId, @PathVariable String role, @Valid @RequestBody RoleChange body, HttpServletRequest request) { return service.revokeRole(actor(request), userId, role, body.reason(), body.confirmation(), requestId(request)); }
    @PutMapping("/tenants/{tenantId}/status") GovernanceService.TenantSummary tenantStatus(@PathVariable UUID tenantId, @Valid @RequestBody TenantStatus body, HttpServletRequest request) { return service.updateTenantStatus(actor(request), tenantId, body.status(), body.reason(), body.confirmation(), requestId(request)); }
    @GetMapping("/feature-flags") List<GovernanceService.FeatureFlag> flags(HttpServletRequest request) { return service.featureFlags(actor(request)); }
    @PutMapping("/feature-flags") GovernanceService.FeatureFlag upsertFlag(@Valid @RequestBody FlagRequest body, HttpServletRequest request) { return service.upsertFeatureFlag(actor(request), body.key(), body.scopeType(), body.tenantId(), body.userId(), body.enabled(), body.owner(), body.reason(), body.effectiveAt(), body.expiresAt(), requestId(request)); }
    @GetMapping("/feature-flags/{key}/resolution") GovernanceService.FlagResolution resolution(@PathVariable String key, HttpServletRequest request) { return service.resolveFlag(actor(request), key); }
    @GetMapping("/mobile-summary") MobileSummary mobileSummary(@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="25") int size, HttpServletRequest request) {
        AuthPrincipal actor = actor(request);
        GovernanceService.Access access = service.access(actor);
        if (!access.platformOperator() || !access.trustedDevice()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "移动平台工作区需要平台运营角色和可信设备");
        }
        PageRequest window = page(page, size);
        List<GovernanceService.TenantSummary> bounded = service.tenants(actor).stream().limit(50).toList();
        List<GovernanceService.TenantSummary> tenants = bounded.stream().skip(window.offset()).limit(window.size()).toList();
        service.auditMobileSummaryAccess(actor, "PLATFORM", window.page(), window.size(), requestId(request));
        return new MobileSummary(service.platformDashboard(actor), tenants, window.page(), window.size(),
                bounded.size(), window.offset() + tenants.size() < bounded.size());
    }
    private AuthPrincipal actor(HttpServletRequest request) { return AuthContext.require(request); }
    private String requestId(HttpServletRequest request) { return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE); }
    public record TenantStatus(@NotBlank String status, @NotBlank @Size(max=500) String reason, @NotBlank String confirmation) { }
    public record FlagRequest(@NotBlank String key, @NotBlank String scopeType, UUID tenantId, UUID userId,
            boolean enabled, @NotBlank @Size(max=120) String owner, @NotBlank @Size(max=500) String reason,
            Instant effectiveAt, Instant expiresAt) { }
    public record RoleChange(@NotBlank @Size(max=500) String reason, Instant expiresAt,
            @NotBlank String confirmation) { }
    private PageRequest page(int page, int size) {
        if (page < 0 || page > 49 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "MOBILE_SUMMARY_PAGE_INVALID: 页码或页大小无效");
        }
        return new PageRequest(page, size, (long) page * size);
    }
    private record PageRequest(int page, int size, long offset) { }
    public record MobileSummary(GovernanceService.Dashboard dashboard,
            List<GovernanceService.TenantSummary> tenants, int page, int size, int total, boolean hasNext) { }
}
