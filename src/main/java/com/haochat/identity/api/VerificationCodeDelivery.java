package com.haochat.identity.api;

import java.util.UUID;

/** Delivery boundary for email/SMS verification codes. Plain codes must never be logged or persisted. */
public interface VerificationCodeDelivery {
    DeliveryResult deliver(UUID tenantId, UUID userId, UUID challengeId, String channel, String destination,
            String verificationCode);

    record DeliveryResult(boolean delivered, String channelHint, String reviewCode) { }
}
