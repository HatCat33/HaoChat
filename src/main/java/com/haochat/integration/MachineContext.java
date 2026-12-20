package com.haochat.integration;

import jakarta.servlet.http.HttpServletRequest;

public final class MachineContext {
    public static final String PRINCIPAL_ATTRIBUTE = MachineContext.class.getName() + ".principal";

    private MachineContext() { }

    public static MachinePrincipal require(HttpServletRequest request) {
        Object value = request.getAttribute(PRINCIPAL_ATTRIBUTE);
        if (value instanceof MachinePrincipal principal) return principal;
        throw new OpenPlatformException(401, "OPEN_PLATFORM_AUTHENTICATION_REQUIRED", "需要有效的应用机器身份");
    }
}
