package com.haochat.approval.api;

import com.haochat.identity.AuthPrincipal;
import java.util.Map;
import java.util.UUID;

public interface ApprovalWorkflowGateway {
    UUID submit(AuthPrincipal actor, UUID definitionId, String requiredTemplateCode, String title,
            Map<String, Object> formData, String requestId);
}
