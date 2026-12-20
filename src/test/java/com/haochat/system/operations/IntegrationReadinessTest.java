package com.haochat.system.operations;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class IntegrationReadinessTest {
    private final MockEnvironment env = new MockEnvironment();
    private static final String EMAIL = "haochat.identity.verification.email-webhook-url";
    private static final String TOKEN = "haochat.identity.verification.webhook-bearer-token";
    private static final String ADDRESS = "https://test.invalid/fixture";

    private OperationsMobileProjection.Capability capability(String name) {
        return new IntegrationReadiness(env).capabilities().stream()
                .filter(item -> item.name().equals(name)).findFirst().orElseThrow();
    }

    @Test void defaultsBlockedAndNamesUnique() {
        var items = new IntegrationReadiness(env).capabilities();
        assertThat(items).hasSize(9).allMatch(item -> item.status().equals("BLOCKED"));
        assertThat(items).extracting(OperationsMobileProjection.Capability::name).doesNotHaveDuplicates();
    }

    @Test void loginAndDeviceGatewaysAreIndependentAndSecretsNeverProjected() {
        env.setProperty(EMAIL, ADDRESS);
        env.setProperty(TOKEN, "a".repeat(40));
        env.setProperty("haochat.identity.device-code-webhook-url", ADDRESS);
        assertThat(capability("EMAIL_CODE").status()).isEqualTo("READY");
        assertThat(capability("SMS_CODE").code()).isEqualTo("SMS_DELIVERY_NOT_CONFIGURED");
        assertThat(capability("DEVICE_CODE").status()).isEqualTo("BLOCKED");
        env.setProperty("haochat.identity.device-code-webhook-token", "b".repeat(40));
        assertThat(capability("DEVICE_CODE").status()).isEqualTo("READY");
        assertThat(new IntegrationReadiness(env).capabilities().toString())
                .doesNotContain("test.invalid", "a".repeat(40), "b".repeat(40));
    }

    @Test void unsafeOrIncompleteSettingsAreNeverDeclared() {
        env.setProperty(TOKEN, "a".repeat(32));
        for (String url : new String[]{"http://test.invalid", ADDRESS + "?x=1", ADDRESS + "#a",
                "https://name@test.invalid", "https://test.invalid:", "https://test.invalid:0", "invalid"}) {
            env.setProperty(EMAIL, url);
            assertThat(capability("EMAIL_CODE").code()).isEqualTo("DELIVERY_CONFIGURATION_INVALID");
        }
        env.setProperty(EMAIL, ADDRESS);
        for (String token : new String[]{"", "a".repeat(31), "a".repeat(32) + " ", "change-me".repeat(5)}) {
            env.setProperty(TOKEN, token);
            assertThat(capability("EMAIL_CODE").status()).isEqualTo("BLOCKED");
        }
    }

    @Test void officeSetupNeverEnablesAnUnimplementedAdapter() {
        String endpoint = "haochat.documents.office-endpoint";
        String key = "haochat.documents.office-callback-secret";
        assertThat(capability("OFFICE").code()).isEqualTo("BLOCKED_EXTERNAL_OFFICE_INTEGRATION");
        env.setProperty(endpoint, ADDRESS);
        assertThat(capability("OFFICE").code()).isEqualTo("OFFICE_CONFIGURATION_INVALID");
        env.setProperty(key, "y".repeat(40));
        var prepared = capability("OFFICE");
        assertThat(prepared.code()).isEqualTo("OFFICE_ADAPTER_PENDING");
        assertThat(prepared.status()).isEqualTo("BLOCKED");
        assertThat(prepared.toString()).doesNotContain(ADDRESS, "y".repeat(40));
        env.setProperty(endpoint, ADDRESS + "?token=x");
        assertThat(capability("OFFICE").code()).isEqualTo("OFFICE_CONFIGURATION_INVALID");
        env.setProperty("haochat.documents.office-adapter", "unknown");
        assertThat(capability("OFFICE").code()).isEqualTo("OFFICE_ADAPTER_UNAVAILABLE");
    }

    @Test void iceSettingsDoNotEnableAndroidOrMeetingsOrOffice() {
        env.setProperty("haochat.rtc.enabled", "true");
        env.setProperty("haochat.rtc.adapter", "webrtc");
        env.setProperty("haochat.rtc.stun-urls", "stun:rtc.test:3478");
        env.setProperty("haochat.rtc.turn-urls", "turns:rtc.test:5349?transport=tcp");
        assertThat(capability("RTC_CALL").status()).isEqualTo("BLOCKED");
        env.setProperty("haochat.rtc.turn-shared-secret", "z".repeat(32));
        assertThat(capability("RTC_CALL").status()).isEqualTo("READY");
        env.setProperty("haochat.rtc.credential-ttl-seconds", "3601");
        assertThat(capability("RTC_CALL").status()).isEqualTo("BLOCKED");
        env.setProperty("haochat.documents.office-adapter", "unknown");
        env.setProperty("haochat.rtc.meeting-adapter", "unknown");
        for (String name : new String[]{"RTC_ENGINE", "RTC_MEETING", "OFFICE", "ANDROID_PUSH"}) {
            assertThat(capability(name).status()).isEqualTo("BLOCKED");
        }
    }
}
