package com.haochat.governance;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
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

@RestController
@RequestMapping("/api/v1/admin/operations")
public class OperationsAdminController {
    private final GovernanceService service;
    public OperationsAdminController(GovernanceService service) { this.service = service; }
    @GetMapping("/dashboard") GovernanceService.Dashboard dashboard(HttpServletRequest request) { return service.operationsDashboard(actor(request)); }
    @GetMapping("/audit-events") List<GovernanceService.AuditRecord> audit(@RequestParam(required=false) UUID tenantId, @RequestParam(required=false) String eventType, @RequestParam(defaultValue="100") int limit, HttpServletRequest request) { return service.auditSearch(actor(request), tenantId, eventType, limit); }
    @GetMapping("/risk-alerts") List<GovernanceService.RiskAlert> alerts(@RequestParam(required=false) String status, HttpServletRequest request) { return service.alerts(actor(request), status); }
    @PostMapping("/risk-alerts/scan") List<GovernanceService.RiskAlert> scan(HttpServletRequest request) { return service.scanAlerts(actor(request), requestId(request)); }
    @PutMapping("/risk-alerts/{alertId}") GovernanceService.RiskAlert handle(@PathVariable UUID alertId, @Valid @RequestBody AlertHandle body, HttpServletRequest request) { return service.handleAlert(actor(request), alertId, body.status(), body.resolution(), body.confirmation(), requestId(request)); }
    @PostMapping("/temporary-access") GovernanceService.TemporaryAccess access(@Valid @RequestBody AccessRequest body, HttpServletRequest request) { return service.createTemporaryAccess(actor(request), body.tenantId(), body.incidentNumber(), body.reason(), body.minutes(), body.confirmation(), requestId(request)); }
    private AuthPrincipal actor(HttpServletRequest request) { return AuthContext.require(request); }
    private String requestId(HttpServletRequest request) { return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE); }
    public record AlertHandle(@NotBlank String status, @NotBlank @Size(max=1000) String resolution, @NotBlank String confirmation) { }
    public record AccessRequest(@NotNull UUID tenantId, @NotBlank @Size(max=100) String incidentNumber,
            @NotBlank @Size(max=500) String reason, @Min(5) @Max(120) int minutes, @NotBlank String confirmation) { }
}
