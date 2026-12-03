package com.haochat.approval;

import com.haochat.approval.api.ApprovalStatusChanged;
import com.haochat.approval.api.ApprovalWorkflowGateway;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.file.api.SecureFileAccess;
import com.haochat.identity.AuthPrincipal;
import com.haochat.notification.api.NotificationPublisher;
import com.haochat.shared.audit.AuditLogPort;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;

/** Stable application port; database implementation lives in the module infrastructure package. */
public abstract class ApprovalService {
    public abstract List<TemplateSummary> templates(AuthPrincipal actor);

    public abstract Definition copyTemplate(AuthPrincipal actor, String templateCode, String requestId);

    public abstract Definition createDefinition(AuthPrincipal actor, DefinitionDraft draft, String requestId);

    public abstract Definition updateDraft(AuthPrincipal actor, UUID definitionId, DefinitionDraft draft, String requestId);

    public abstract Definition publish(AuthPrincipal actor, UUID definitionId, String confirmation, String requestId);

    public abstract Definition disable(AuthPrincipal actor, UUID definitionId, String confirmation, String requestId);

    public abstract List<DefinitionSummary> definitions(AuthPrincipal actor);

    public abstract Definition definition(AuthPrincipal actor, UUID definitionId, boolean preferDraft);

    public abstract Instance submit(AuthPrincipal actor, UUID definitionId, String title, Map<String, Object> formData,
                String requestId);

    public abstract Instance submit(AuthPrincipal actor, UUID definitionId, String title, Map<String, Object> formData,
                List<UUID> requestedFileIds, String requestId);

    public abstract UUID submit(AuthPrincipal actor, UUID definitionId, String requiredTemplateCode, String title,
                Map<String, Object> formData, String requestId);

    public abstract List<InstanceSummary> instances(AuthPrincipal actor, String view);

    public abstract List<Task> tasks(AuthPrincipal actor);

    public abstract Instance instance(AuthPrincipal actor, UUID instanceId);

    public abstract Instance decide(AuthPrincipal actor, UUID taskId, String decision, String opinion, String requestId);

    public abstract Instance withdraw(AuthPrincipal actor, UUID instanceId, String reason, String confirmation,
                String requestId);

    public abstract Instance remind(AuthPrincipal actor, UUID instanceId, String requestId);

    public abstract Instance transfer(AuthPrincipal actor, UUID taskId, UUID toUserId, String reason, String requestId);

    public abstract Instance returnToPrevious(AuthPrincipal actor, UUID taskId, String reason, String confirmation,
                String requestId);

    public abstract Instance countersign(AuthPrincipal actor, UUID taskId, UUID userId, String reason, String requestId);

    public record DefinitionDraft(String name, String description, List<FormField> fields, List<FlowStep> steps,
                List<UUID> watcherUserIds) { }

    public record FormField(String key, String label, String type, boolean required, List<String> options) { }

    public record FlowStep(String name, String mode, List<UUID> approverUserIds, Condition condition) { }

    public record Condition(String fieldKey, String operator, String value) { }

    public record DefinitionSummary(UUID id, String name, String description, String status, int currentVersion,
                String templateCode, Instant updatedAt) { }

    public record TemplateSummary(String code, String name, String description, int fieldCount) { }

    public record Definition(UUID id, String name, String description, String status, int currentVersion,
                Integer displayedVersion, List<FormField> fields, List<FlowStep> steps, List<UUID> watcherUserIds) { }

    public record InstanceSummary(UUID id, String title, String definitionName, String applicantName, String status,
                int currentStep, Instant submittedAt) { }

    public record Task(UUID id, UUID instanceId, String title, String applicantName, int stepIndex, String stepName,
                String mode, String status, Instant createdAt) { }

    public record TaskDetail(UUID id, int stepIndex, String stepName, String mode, int roundNo, UUID assigneeUserId,
                String assigneeName, String status, String decision, String opinion, Instant createdAt, Instant decidedAt) { }

    public record Trace(String action, UUID actorUserId, String actorName, String opinion, Integer fromStep,
                Integer toStep, String fromStatus, String toStatus, UUID deviceId, UUID sessionId, String requestId,
                Instant createdAt) { }

    public record Instance(UUID id, UUID definitionId, String definitionName, int definitionVersion,
                UUID applicantUserId, String applicantName, String title, Map<String, Object> formData, String status,
                int currentStep, Instant submittedAt, Instant completedAt, List<TaskDetail> tasks, List<Trace> traces,
                List<Attachment> attachments) { }

    public record Attachment(UUID fileId, String displayName, String mediaType, long sizeBytes,
                boolean previewSupported, Set<Permission> permissions) { }
}
