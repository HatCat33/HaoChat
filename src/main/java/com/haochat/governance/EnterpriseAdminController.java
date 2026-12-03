package com.haochat.governance;

import com.haochat.identity.AuthContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/enterprise")
public class EnterpriseAdminController {
    private final GovernanceService service;
    public EnterpriseAdminController(GovernanceService service) { this.service = service; }
    @GetMapping("/dashboard")
    GovernanceService.Dashboard dashboard(HttpServletRequest request) {
        return service.enterpriseDashboard(AuthContext.require(request));
    }
}
