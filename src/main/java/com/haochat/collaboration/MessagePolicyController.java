package com.haochat.collaboration;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import com.haochat.shared.audit.AuditLogPort;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/message-policy")
public class MessagePolicyController {
    private final MessagePolicyRepository policies;
    private final AuditLogPort auditLog;
    private final MessageRetentionService retention;

    public MessagePolicyController(MessagePolicyRepository policies, AuditLogPort auditLog,
            MessageRetentionService retention) {
        this.policies = policies;
        this.auditLog = auditLog;
        this.retention = retention;
    }

    @GetMapping
    Policy policy(HttpServletRequest request) {
        AuthPrincipal actor = requireAdmin(request);
        return policies.find(actor.tenantId()).orElse(Policy.defaults());
    }

    @PutMapping
    @Transactional
    Policy update(@Valid @RequestBody PolicyRequest body, HttpServletRequest request) {
        AuthPrincipal actor = requireAdmin(request);
        if (!"CONFIRM_PRIVACY_POLICY".equals(body.confirmation())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "隐私策略变更需要显式确认");
        }
        policies.save(actor.tenantId(), actor.userId(), body);
        audit(actor, "MESSAGE_POLICY_UPDATED", actor.tenantId(), requestId(request));
        return policy(request);
    }

    @PostMapping("/retention-runs")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    RetentionRun run(@Valid @RequestBody RetentionRequest body, HttpServletRequest request) {
        AuthPrincipal actor = requireAdmin(request);
        if (!"RUN_RETENTION".equals(body.confirmation())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "执行留存清理需要精确确认词");
        }
        MessageRetentionService.Result result = retention.runManual(actor, requestId(request));
        return new RetentionRun(result.id(), result.cutoffAt(), result.directMessagesRedacted(),
                result.groupMessagesRedacted(), result.status());
    }

    private AuthPrincipal principal(HttpServletRequest request) { return AuthContext.require(request); }
    private AuthPrincipal requireAdmin(HttpServletRequest request) {
        AuthPrincipal actor = principal(request);
        if (!actor.isTenantAdmin()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "需要租户管理员权限");
        return actor;
    }
    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }
    private void audit(AuthPrincipal actor, String event, UUID targetId, String requestId) {
        auditLog.append(actor, event, "MESSAGE_POLICY", targetId, requestId);
    }

    public record Policy(int recallMinutes, boolean editEnabled, int editMinutes, int retentionDays,
            boolean notificationPreviewEnabled, boolean sensitiveScreenCaptureBlocked,
            boolean dynamicWatermarkEnabled, Instant updatedAt) {
        public static Policy defaults() { return new Policy(5, true, 15, 365, false, true, true, null); }
    }
    public record PolicyRequest(@Min(1) @Max(1440) int recallMinutes, boolean editEnabled,
            @Min(1) @Max(1440) int editMinutes, @Min(30) @Max(3650) int retentionDays,
            boolean notificationPreviewEnabled, boolean sensitiveScreenCaptureBlocked,
            boolean dynamicWatermarkEnabled, @NotBlank String confirmation) { }
    public record RetentionRequest(@NotBlank String confirmation) { }
    public record RetentionRun(UUID id, Instant cutoffAt, int directMessagesRedacted,
            int groupMessagesRedacted, String status) { }
}
