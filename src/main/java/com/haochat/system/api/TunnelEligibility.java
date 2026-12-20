package com.haochat.system.api;

import org.springframework.core.env.Environment;

/** Explicit opt-in for an isolated test instance. Never disclose individual configuration values. */
final class TunnelEligibility {
    static final String HEADER = "X-HaoChat-Tunnel-Check";
    static final String VERSION = "mobile-test-v1";

    private TunnelEligibility() {}

    static boolean permits(Environment env, String requested) {
        if (!VERSION.equals(requested)) return false;
        String environment = env.getProperty("haochat.environment", "");
        return ("development".equals(environment) || "test".equals(environment))
                && "true".equals(env.getProperty("haochat.test-tunnel.enabled"))
                && "false".equals(env.getProperty("haochat.identity.bootstrap-enabled"))
                && "false".equals(env.getProperty("haochat.identity.local-review-device-code-enabled"))
                && "false".equals(env.getProperty("haochat.identity.verification.local-review-enabled"))
                && "true".equals(env.getProperty("haochat.security.rate-limit.enabled"));
    }
}
