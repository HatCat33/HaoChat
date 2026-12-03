package com.haochat.identity;

import com.haochat.identity.api.DeviceChallengeDelivery;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
final class UnavailableDeviceChallengeDelivery implements DeviceChallengeDelivery {
    private final boolean localReviewCodeEnabled;

    UnavailableDeviceChallengeDelivery(
            @Value("${haochat.identity.local-review-device-code-enabled:false}") boolean localReviewCodeEnabled) {
        this.localReviewCodeEnabled = localReviewCodeEnabled;
    }

    @Override
    public DeliveryResult deliver(UUID tenantId, UUID userId, UUID challengeId, String verificationCode) {
        if (localReviewCodeEnabled) {
            return new DeliveryResult(true, "本机审核页面（仅当前本地环境）", verificationCode);
        }
        return new DeliveryResult(false, "未配置已验证的投递渠道", null);
    }
}
