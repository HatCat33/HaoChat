package com.haochat.approval.api;

import java.util.UUID;

public record ApprovalStatusChanged(UUID tenantId, UUID instanceId, UUID applicantUserId, String status,
        UUID actorUserId, UUID deviceId, UUID sessionId, String requestId) { }
