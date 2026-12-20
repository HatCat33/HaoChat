package com.haochat.system.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TunnelEligibilityTest {
    private final MockEnvironment env = new MockEnvironment()
            .withProperty("haochat.environment", "development")
            .withProperty("haochat.test-tunnel.enabled", "true")
            .withProperty("haochat.identity.bootstrap-enabled", "false")
            .withProperty("haochat.identity.local-review-device-code-enabled", "false")
            .withProperty("haochat.identity.verification.local-review-enabled", "false")
            .withProperty("haochat.security.rate-limit.enabled", "true");

    @Test void onlyIncludesMarkerOnExplicitRequest() {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        var echo = new EchoController(env);
        var input = new EchoController.EchoRequest("hello");
        assertThat(echo.echo(input, request, response)).containsOnlyKeys("message");
        assertThat(response.containsHeader(TunnelEligibility.HEADER)).isFalse();
        request.addHeader(TunnelEligibility.HEADER, TunnelEligibility.VERSION);
        assertThat(echo.echo(input, request, response)).containsEntry("message", "hello");
        assertThat(response.getHeader(TunnelEligibility.HEADER)).isEqualTo(TunnelEligibility.VERSION);
    }

    @Test void noProductionOrUnknownEnvironment() {
        assertThat(allowed()).isTrue();
        env.setProperty("haochat.environment", "test");
        assertThat(allowed()).isTrue();
        for (String environment : new String[]{"production", "staging", ""}) {
            env.setProperty("haochat.environment", environment);
            assertThat(allowed()).isFalse();
        }
    }

    @Test void eachSafetySettingMustBeExplicitAndSafe() {
        assertThat(TunnelEligibility.permits(new MockEnvironment(), TunnelEligibility.VERSION)).isFalse();
        assertThat(TunnelEligibility.permits(env, "unknown")).isFalse();
        for (String key : new String[]{"haochat.test-tunnel.enabled", "haochat.identity.bootstrap-enabled",
                "haochat.identity.local-review-device-code-enabled",
                "haochat.identity.verification.local-review-enabled", "haochat.security.rate-limit.enabled"}) {
            String previous = env.getRequiredProperty(key);
            env.setProperty(key, Boolean.toString(!Boolean.parseBoolean(previous)));
            assertThat(allowed()).as(key).isFalse();
            env.setProperty(key, "unknown");
            assertThat(allowed()).as(key).isFalse();
            env.setProperty(key, previous);
        }
    }

    private boolean allowed() {
        return TunnelEligibility.permits(env, TunnelEligibility.VERSION);
    }
}
