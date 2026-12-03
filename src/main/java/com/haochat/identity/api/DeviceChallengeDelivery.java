package com.haochat.identity.api;

import java.util.UUID;

/** Public identity-module port. Implementations must never log or persist the plain verification code. */
public interface DeviceChallengeDelivery {
    DeliveryResult deliver(UUID tenantId, UUID userId, UUID challengeId, String verificationCode);

    /** reviewCode must stay null outside an explicitly enabled local review environment. */
    record DeliveryResult(boolean delivered, String channelHint, String reviewCode) { }
}
