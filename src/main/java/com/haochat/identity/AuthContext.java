package com.haochat.identity;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class AuthContext {

    public static final String PRINCIPAL_ATTRIBUTE = AuthContext.class.getName() + ".principal";

    private AuthContext() {
    }

    public static AuthPrincipal require(HttpServletRequest request) {
        AuthPrincipal principal = (AuthPrincipal) request.getAttribute(PRINCIPAL_ATTRIBUTE);
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "需要登录");
        }
        return principal;
    }

    public static UUID tenantId(HttpServletRequest request) {
        return require(request).tenantId();
    }
}
