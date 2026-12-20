package com.haochat.system.operations.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigurationDoctorTest {
    @TempDir java.nio.file.Path storage;

    @Test
    void failsClosedWithoutPrintingSecretValues() throws Exception {
        Map<String, String> env = base();
        env.put("HAOCHAT_ENVIRONMENT", "production");
        env.put("HAOCHAT_PUBLIC_BASE_URL", "http://internal.example");
        env.put("HAOCHAT_BOOTSTRAP_TOKEN", "secret-bootstrap-value");
        env.put("HAOCHAT_BOOTSTRAP_ENABLED", "false");

        ConfigurationDoctor.Result result = ConfigurationDoctor.inspect(env);

        assertThat(result.exitCode()).isEqualTo(ConfigurationDoctor.DEPENDENCY_UNREACHABLE);
        assertThat(result.toJson()).contains("PRODUCTION_REVIEW_OR_BOOTSTRAP_FORBIDDEN")
                .doesNotContain("secret-bootstrap-value", env.get("HAOCHAT_DB_PASSWORD"));
    }

    @Test
    void rejectsUnsafeStorageBeforeUsingIt() {
        Map<String, String> env = base();
        env.put("HAOCHAT_FILES_STORAGE_PATH", "/app");

        ConfigurationDoctor.Result result = ConfigurationDoctor.inspect(env);

        assertThat(result.exitCode()).isEqualTo(ConfigurationDoctor.UNSAFE_STORAGE);
        assertThat(result.checks()).anyMatch(check -> check.code().equals("STORAGE_PATH_UNSAFE"));
    }

    @Test
    void outputHasStableSchemaAndSortedChecks() throws Exception {
        Map<String, String> env = base();
        ConfigurationDoctor.Result result = ConfigurationDoctor.inspect(env);

        assertThat(result.toJson()).startsWith("{\"schemaVersion\":\"haochat.config-doctor.v1\"")
                .contains("\"exitCode\":20", "\"checks\":[")
                .doesNotContain(env.get("HAOCHAT_REDIS_PASSWORD"));
        assertThat(result.checks()).isSortedAccordingTo(java.util.Comparator.comparing(ConfigurationDoctor.Check::id));
        assertThat(Files.isDirectory(storage)).isTrue();
    }

    @Test
    void enabledExternalDependenciesRequireOnlyExplicitPreflightTargetsAndSecrets() {
        Map<String, String> env = base();
        env.put("HAOCHAT_OPEN_PLATFORM_WEBHOOKS_ENABLED", "true");
        env.put("HAOCHAT_OPEN_PLATFORM_SIGNING_MASTER_KEY", "webhook-signing-key-at-least-thirty-two-characters");
        env.put("HAOCHAT_RTC_ENABLED", "true");
        env.put("HAOCHAT_RTC_ADAPTER", "controlled");
        env.put("HAOCHAT_RTC_TURN_URLS", "turn:rtc.example.invalid:3478");
        env.put("HAOCHAT_RTC_TURN_SHARED_SECRET", "rtc-shared-secret-at-least-thirty-two-characters");
        env.put("HAOCHAT_DOCUMENT_OFFICE_ADAPTER", "controlled");

        ConfigurationDoctor.Result result = ConfigurationDoctor.inspect(env);

        assertThat(result.checks()).extracting(ConfigurationDoctor.Check::code)
                .contains("WEBHOOK_UNREACHABLE", "RTC_DEPENDENCY_INVALID", "OFFICE_SECRET_MISSING_OR_SHORT");
        assertThat(result.toJson()).doesNotContain(env.get("HAOCHAT_OPEN_PLATFORM_SIGNING_MASTER_KEY"),
                env.get("HAOCHAT_RTC_TURN_SHARED_SECRET"));
    }

    @Test
    void deliveryChecksAreOfflineAndRedactAddresses() {
        Map<String, String> env = base();
        String token = java.util.UUID.randomUUID().toString();
        env.put("HAOCHAT_DEVICE_CODE_WEBHOOK_URL", "https://device.invalid/code");
        env.put("HAOCHAT_DEVICE_CODE_WEBHOOK_TOKEN", token);
        env.put("HAOCHAT_EMAIL_CODE_WEBHOOK_URL", "https://email.invalid/code");
        env.put("HAOCHAT_PHONE_CODE_WEBHOOK_URL", "http://phone.invalid/");
        env.put("HAOCHAT_VERIFICATION_WEBHOOK_TOKEN", token);
        var result = ConfigurationDoctor.inspect(env);
        assertThat(result.checks()).extracting(ConfigurationDoctor.Check::code)
                .contains("DELIVERY_CONFIGURATION_VALID", "DELIVERY_CONFIGURATION_INVALID");
        assertThat(result.toJson()).doesNotContain(token, "device.invalid", "email.invalid", "phone.invalid");
        env.remove("HAOCHAT_PHONE_CODE_WEBHOOK_URL");
        env.remove("HAOCHAT_DEVICE_CODE_WEBHOOK_TOKEN");
        assertThat(ConfigurationDoctor.inspect(env).checks()).extracting(ConfigurationDoctor.Check::code)
                .contains("DELIVERY_CONFIGURATION_VALID", "DELIVERY_CONFIGURATION_INVALID");
    }

    @Test
    void unsupportedAdaptersCannotPassBySupplyingAHost() {
        var env = base();
        env.put("HAOCHAT_DOCUMENT_OFFICE_ADAPTER", "pending");
        env.put("HAOCHAT_DOCUMENT_OFFICE_CALLBACK_SECRET", java.util.UUID.randomUUID().toString());
        env.put("HAOCHAT_RTC_MEETING_ADAPTER", "pending");
        assertThat(ConfigurationDoctor.inspect(env).checks()).extracting(ConfigurationDoctor.Check::code)
                .contains("OFFICE_ADAPTER_UNAVAILABLE", "RTC_DEPENDENCY_INVALID", "DELIVERY_DISABLED");
    }

    @Test
    void rejectsInvalidIceLifetimeBeforeAnyRtcConnection() {
        var env = base();
        env.put("HAOCHAT_RTC_ENABLED", "true");
        env.put("HAOCHAT_RTC_ADAPTER", "webrtc");
        env.put("HAOCHAT_RTC_TURN_SHARED_SECRET", java.util.UUID.randomUUID().toString());
        env.put("HAOCHAT_RTC_STUN_URLS", "stun:example.invalid");
        env.put("HAOCHAT_RTC_TURN_URLS", "turns:example.invalid");
        env.put("HAOCHAT_RTC_PREFLIGHT_HOST", "127.0.0.1");
        env.put("HAOCHAT_RTC_CREDENTIAL_TTL_SECONDS", "3601");
        assertThat(ConfigurationDoctor.inspect(env).checks()).extracting(ConfigurationDoctor.Check::code)
                .contains("RTC_DEPENDENCY_INVALID");
    }

    private Map<String, String> base() {
        Map<String, String> env = new HashMap<>();
        env.put("HAOCHAT_PUBLIC_BASE_URL", "http://127.0.0.1:18080");
        env.put("HAOCHAT_TRUSTED_PROXY_HOPS", "0");
        env.put("HAOCHAT_DB_URL", "jdbc:postgresql://127.0.0.1:1/isolated");
        env.put("HAOCHAT_DB_USERNAME", "haochat");
        env.put("HAOCHAT_DB_PASSWORD", "database-password-long-enough");
        env.put("HAOCHAT_REDIS_HOST", "127.0.0.1");
        env.put("HAOCHAT_REDIS_PORT", "1");
        env.put("HAOCHAT_REDIS_PASSWORD", "redis-password-long-enough");
        env.put("HAOCHAT_METRICS_TOKEN", "metrics-token-at-least-thirty-two-characters");
        env.put("HAOCHAT_FILES_STORAGE_PATH", storage.toString());
        env.put("HAOCHAT_MIN_FREE_BYTES", "1");
        return env;
    }
}
