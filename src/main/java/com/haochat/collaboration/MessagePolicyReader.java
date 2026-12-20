package com.haochat.collaboration;

import java.util.UUID;

/** Public read contract for message behavior; consumers do not access the policy table. */
public interface MessagePolicyReader {
    Policy behaviorFor(UUID tenantId);

    record Policy(int recallMinutes, boolean editEnabled, int editMinutes,
            boolean notificationPreviewEnabled, boolean sensitiveScreenCaptureBlocked,
            boolean dynamicWatermarkEnabled) {
        public static Policy defaults() {
            return new Policy(5, true, 15, false, true, true);
        }
    }
}
