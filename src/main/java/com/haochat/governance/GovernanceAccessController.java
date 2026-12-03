package com.haochat.governance;

import com.haochat.identity.AuthContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class GovernanceAccessController {
    private final GovernanceService service;

    public GovernanceAccessController(GovernanceService service) {
        this.service = service;
    }

    @GetMapping("/access")
    GovernanceService.Access access(HttpServletRequest request) {
        return service.access(AuthContext.require(request));
    }
}
