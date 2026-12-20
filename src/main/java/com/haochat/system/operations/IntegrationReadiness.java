package com.haochat.system.operations;

import com.haochat.rtc.api.IceConfiguration;
import com.haochat.shared.api.DeliverySettings;
import com.haochat.system.operations.OperationsMobileProjection.Capability;
import java.util.List;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Capture only low-cardinality decisions at startup. Never retain endpoints or secrets. */
@Component
final class IntegrationReadiness {
    private final List<Capability> capabilities;

    IntegrationReadiness(Environment env) {
        String loginToken = env.getProperty("haochat.identity.verification.webhook-bearer-token");
        boolean ice = env.getProperty("haochat.rtc.enabled", Boolean.class, false)
                && "webrtc".equals(env.getProperty("haochat.rtc.adapter"))
                && IceConfiguration.valid(IceConfiguration.urls(env.getProperty("haochat.rtc.stun-urls")),
                        IceConfiguration.urls(env.getProperty("haochat.rtc.turn-urls")))
                && IceConfiguration.validSecret(env.getProperty("haochat.rtc.turn-shared-secret"))
                && IceConfiguration.validLifetime(env.getProperty("haochat.rtc.credential-ttl-seconds", "600"));
        capabilities = List.of(
                capability("RTC_CALL", ice, "BLOCKED_EXTERNAL_RTC_MEDIA_E2E",
                        "核对 WebRTC、STUN、TURN/TLS 和中继凭据"),
                capability("RTC_ENGINE", false, "ANDROID_MEDIA_ENGINE_PENDING", "Android 真实媒体引擎待接入"),
                capability("RTC_MEETING", false, "BLOCKED_EXTERNAL_MEETING_MEDIA_E2E", "会议媒体适配器待接入"),
                office(env),
                capability("PUBLIC_WEBHOOK", env.getProperty("haochat.open-platform.webhooks.enabled", Boolean.class, false),
                        "BLOCKED_PUBLIC_WEBHOOK_E2E", "需生产 DNS、受信 TLS 与受控出口"),
                delivery("EMAIL_CODE", "EMAIL_DELIVERY_NOT_CONFIGURED",
                        env.getProperty("haochat.identity.verification.email-webhook-url"), loginToken),
                delivery("SMS_CODE", "SMS_DELIVERY_NOT_CONFIGURED",
                        env.getProperty("haochat.identity.verification.phone-webhook-url"), loginToken),
                delivery("DEVICE_CODE", "DEVICE_DELIVERY_NOT_CONFIGURED",
                        env.getProperty("haochat.identity.device-code-webhook-url"),
                        env.getProperty("haochat.identity.device-code-webhook-token")),
                capability("ANDROID_PUSH", false, "VENDOR_PUSH_PENDING", "仅周期补偿，厂商通道待接入"));
    }

    List<Capability> capabilities() { return capabilities; }

    private static Capability office(Environment env) {
        String endpoint = env.getProperty("haochat.documents.office-endpoint", "");
        String secret = env.getProperty("haochat.documents.office-callback-secret", "");
        if (!"disabled".equals(env.getProperty("haochat.documents.office-adapter", "disabled"))) {
            return capability("OFFICE", false, "OFFICE_ADAPTER_UNAVAILABLE", "当前版本仅支持 disabled");
        }
        if (endpoint.isBlank() && secret.isBlank()) {
            return capability("OFFICE", false, "BLOCKED_EXTERNAL_OFFICE_INTEGRATION", "外部编辑与版本回写待接入");
        }
        if (!DeliverySettings.validAddress(endpoint) || !DeliverySettings.validToken(secret)) {
            return capability("OFFICE", false, "OFFICE_CONFIGURATION_INVALID", "核对 HTTPS 端点与独立回调密钥");
        }
        return capability("OFFICE", false, "OFFICE_ADAPTER_PENDING", "已提供配置，缺少适配器与回写验证");
    }

    private static Capability delivery(String name, String absent, String url, String token) {
        if (url == null || url.isBlank()) return capability(name, false, absent, "尚未配置投递地址");
        return capability(name, DeliverySettings.validAddress(url) && DeliverySettings.validToken(token),
                "DELIVERY_CONFIGURATION_INVALID", "核对 HTTPS 地址和独立密钥文件");
    }

    private static Capability capability(String name, boolean declared, String code, String detail) {
        return new Capability(name, declared ? "READY" : "BLOCKED", declared ? "CONFIGURED" : code,
                declared ? "配置已声明，尚需实际环境验证" : detail);
    }
}
