package com.haochat.governance;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import com.haochat.integration.api.OpenPlatformOperationsProjection;
import com.haochat.system.operations.OperationsMobileProjection;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
@RequestMapping("/api/v1/admin/operations")
public class OperationsAdminController {
    private final GovernanceService service;
    private final OperationsMobileProjection operationsProjection;
    private final OpenPlatformOperationsProjection openPlatformProjection;
    public OperationsAdminController(GovernanceService service, OperationsMobileProjection operationsProjection,
            OpenPlatformOperationsProjection openPlatformProjection) {
        this.service = service;
        this.operationsProjection = operationsProjection;
        this.openPlatformProjection = openPlatformProjection;
    }
    @GetMapping("/integrations")
    List<OperationsMobileProjection.Capability> integrations(HttpServletRequest request) {
        AuthPrincipal actor = actor(request);
        GovernanceService.Access access = service.access(actor);
        if (!access.operations() || !access.trustedDevice()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "查看集成配置需要运维权限和可信设备");
        }
        service.auditIntegrationConfigurationAccess(actor, requestId(request));
        return operationsProjection.readiness();
    }

    @GetMapping("/dashboard") GovernanceService.Dashboard dashboard(HttpServletRequest request) { return service.operationsDashboard(actor(request)); }
    @GetMapping("/audit-events") List<GovernanceService.AuditRecord> audit(@RequestParam(required=false) UUID tenantId, @RequestParam(required=false) String eventType, @RequestParam(defaultValue="100") int limit, HttpServletRequest request) { return service.auditSearch(actor(request), tenantId, eventType, limit); }
    @GetMapping("/risk-alerts") List<GovernanceService.RiskAlert> alerts(@RequestParam(required=false) String status, HttpServletRequest request) { return service.alerts(actor(request), status); }
    @PostMapping("/risk-alerts/scan") List<GovernanceService.RiskAlert> scan(HttpServletRequest request) { return service.scanAlerts(actor(request), requestId(request)); }
    @PutMapping("/risk-alerts/{alertId}") GovernanceService.RiskAlert handle(@PathVariable UUID alertId, @Valid @RequestBody AlertHandle body, HttpServletRequest request) { return service.handleAlert(actor(request), alertId, body.status(), body.resolution(), body.confirmation(), body.idempotencyKey(), requestId(request)); }
    @PostMapping("/temporary-access") GovernanceService.TemporaryAccess access(@Valid @RequestBody AccessRequest body, HttpServletRequest request) { return service.createTemporaryAccess(actor(request), body.tenantId(), body.incidentNumber(), body.reason(), body.minutes(), body.confirmation(), requestId(request)); }
    @GetMapping("/mobile-summary") MobileSummary mobileSummary(@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="25") int size, HttpServletRequest request) {
        AuthPrincipal actor = actor(request);
        GovernanceService.Access access = service.access(actor);
        if ((!access.operations() && !access.securityAuditor()) || !access.trustedDevice()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "移动运维工作区需要有效角色和可信设备");
        }
        PageRequest window = page(page, size);
        List<GovernanceService.RiskAlert> boundedAlerts = service.alerts(actor, null).stream().limit(50).toList();
        List<GovernanceService.AuditRecord> boundedAudit = service.auditSearch(actor, null, null, 50);
        List<GovernanceService.RiskAlert> alerts = boundedAlerts.stream().skip(window.offset()).limit(window.size()).toList();
        List<GovernanceService.AuditRecord> events = boundedAudit.stream().skip(window.offset()).limit(window.size()).toList();
        service.auditMobileSummaryAccess(actor, "OPERATIONS", window.page(), window.size(), requestId(request));
        boolean hasNext = window.offset() + Math.max(alerts.size(), events.size())
                < Math.max(boundedAlerts.size(), boundedAudit.size());
        return new MobileSummary(service.operationsDashboard(actor), operationsProjection.snapshot(),
                openPlatformProjection.snapshot(), alerts, events, window.page(), window.size(), hasNext);
    }
    private AuthPrincipal actor(HttpServletRequest request) { return AuthContext.require(request); }
    private String requestId(HttpServletRequest request) { return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE); }
    public record AlertHandle(@NotBlank String status, @NotBlank @Size(max=1000) String resolution,
            @NotBlank String confirmation, @Size(max=120) String idempotencyKey) { }
    public record AccessRequest(@NotNull UUID tenantId, @NotBlank @Size(max=100) String incidentNumber,
            @NotBlank @Size(max=500) String reason, @Min(5) @Max(120) int minutes, @NotBlank String confirmation) { }
    public record MobileSummary(GovernanceService.Dashboard dashboard,
            OperationsMobileProjection.Snapshot readiness, OpenPlatformOperationsProjection.Status openPlatform,
            List<GovernanceService.RiskAlert> riskAlerts, List<GovernanceService.AuditRecord> auditEvents,
            int page, int size, boolean hasNext) { }
    private PageRequest page(int page, int size) {
        if (page < 0 || page > 49 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "MOBILE_SUMMARY_PAGE_INVALID: 页码或页大小无效");
        }
        return new PageRequest(page, size, (long) page * size);
    }
    private record PageRequest(int page, int size, long offset) { }
}
