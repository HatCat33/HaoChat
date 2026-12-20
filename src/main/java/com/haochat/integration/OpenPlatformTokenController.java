package com.haochat.integration;

import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/open-platform")
public class OpenPlatformTokenController {
    private final OpenPlatformService service;

    public OpenPlatformTokenController(OpenPlatformService service) { this.service = service; }

    @PostMapping("/token")
    OpenPlatformService.TokenResponse token(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Basic ")) invalid();
        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(authorization.substring(6).trim()),
                    StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            return invalid();
        }
        int separator = decoded.indexOf(':');
        if (separator < 1) return invalid();
        UUID applicationId;
        try {
            applicationId = UUID.fromString(decoded.substring(0, separator));
        } catch (IllegalArgumentException exception) {
            return invalid();
        }
        return service.issueToken(applicationId, decoded.substring(separator + 1), request.getRemoteAddr(),
                (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE));
    }

    private <T> T invalid() {
        throw new OpenPlatformException(401, "OPEN_PLATFORM_CREDENTIAL_INVALID", "应用凭据无效、过期或已撤销");
    }
}
