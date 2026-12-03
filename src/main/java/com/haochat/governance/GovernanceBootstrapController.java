package com.haochat.governance;

import com.haochat.identity.AuthContext;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin/bootstrap")
public class GovernanceBootstrapController {
    private final GovernanceService service;
    private final String bootstrapToken;

    public GovernanceBootstrapController(GovernanceService service,
            @Value("${haochat.identity.bootstrap-token:}") String bootstrapToken) {
        this.service = service;
        this.bootstrapToken = bootstrapToken;
    }

    @PostMapping("/platform-operator")
    GovernanceService.Access bootstrap(@RequestHeader(name = "X-HaoChat-Bootstrap-Token", required = false)
            String suppliedToken, @Valid @RequestBody BootstrapRequest body, HttpServletRequest request) {
        if (bootstrapToken.isBlank() || !MessageDigest.isEqual(bootstrapToken.getBytes(StandardCharsets.UTF_8),
                (suppliedToken == null ? "" : suppliedToken).getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "请求的资源不存在");
        return service.bootstrapPlatformOperator(AuthContext.require(request), body.reason(),
                (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE));
    }

    public record BootstrapRequest(@NotBlank @Size(max = 500) String reason) { }
}
