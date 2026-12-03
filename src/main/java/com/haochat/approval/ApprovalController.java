package com.haochat.approval;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/approvals")
public class ApprovalController {

    private final ApprovalService approvalService;

    public ApprovalController(ApprovalService approvalService) {
        this.approvalService = approvalService;
    }

    @GetMapping("/definitions")
    List<ApprovalService.DefinitionSummary> definitions(HttpServletRequest request) {
        return approvalService.definitions(principal(request));
    }

    @GetMapping("/templates")
    List<ApprovalService.TemplateSummary> templates(HttpServletRequest request) {
        return approvalService.templates(principal(request));
    }

    @PostMapping("/templates/{templateCode}/copy")
    @ResponseStatus(HttpStatus.CREATED)
    ApprovalService.Definition copyTemplate(@PathVariable String templateCode, HttpServletRequest request) {
        return approvalService.copyTemplate(principal(request), templateCode, requestId(request));
    }

    @GetMapping("/definitions/{definitionId}")
    ApprovalService.Definition definition(@PathVariable UUID definitionId,
            @RequestParam(defaultValue = "false") boolean draft, HttpServletRequest request) {
        return approvalService.definition(principal(request), definitionId, draft);
    }

    @PostMapping("/definitions")
    @ResponseStatus(HttpStatus.CREATED)
    ApprovalService.Definition create(@Valid @RequestBody DefinitionRequest body, HttpServletRequest request) {
        return approvalService.createDefinition(principal(request), body.toDraft(), requestId(request));
    }

    @PutMapping("/definitions/{definitionId}/draft")
    ApprovalService.Definition updateDraft(@PathVariable UUID definitionId,
            @Valid @RequestBody DefinitionRequest body, HttpServletRequest request) {
        return approvalService.updateDraft(principal(request), definitionId, body.toDraft(), requestId(request));
    }

    @PostMapping("/definitions/{definitionId}/publish")
    ApprovalService.Definition publish(@PathVariable UUID definitionId, @Valid @RequestBody Confirmation body,
            HttpServletRequest request) {
        return approvalService.publish(principal(request), definitionId, body.confirmation(), requestId(request));
    }

    @PostMapping("/definitions/{definitionId}/disable")
    ApprovalService.Definition disable(@PathVariable UUID definitionId, @Valid @RequestBody Confirmation body,
            HttpServletRequest request) {
        return approvalService.disable(principal(request), definitionId, body.confirmation(), requestId(request));
    }

    @PostMapping("/instances")
    @ResponseStatus(HttpStatus.CREATED)
    ApprovalService.Instance submit(@Valid @RequestBody SubmitRequest body, HttpServletRequest request) {
        return approvalService.submit(principal(request), body.definitionId(), body.title(), body.formData(), body.fileIds(),
                requestId(request));
    }

    @GetMapping("/instances")
    List<ApprovalService.InstanceSummary> instances(@RequestParam(defaultValue = "MINE") String view,
            HttpServletRequest request) {
        return approvalService.instances(principal(request), view);
    }

    @GetMapping("/instances/{instanceId}")
    ApprovalService.Instance instance(@PathVariable UUID instanceId, HttpServletRequest request) {
        return approvalService.instance(principal(request), instanceId);
    }

    @GetMapping("/tasks")
    List<ApprovalService.Task> tasks(HttpServletRequest request) {
        return approvalService.tasks(principal(request));
    }

    @PostMapping("/tasks/{taskId}/decision")
    ApprovalService.Instance decide(@PathVariable UUID taskId, @Valid @RequestBody DecisionRequest body,
            HttpServletRequest request) {
        return approvalService.decide(principal(request), taskId, body.decision(), body.opinion(), requestId(request));
    }

    @PostMapping("/instances/{instanceId}/withdraw")
    ApprovalService.Instance withdraw(@PathVariable UUID instanceId, @Valid @RequestBody WithdrawRequest body,
            HttpServletRequest request) {
        return approvalService.withdraw(principal(request), instanceId, body.reason(), body.confirmation(),
                requestId(request));
    }

    @PostMapping("/instances/{instanceId}/remind")
    ApprovalService.Instance remind(@PathVariable UUID instanceId, HttpServletRequest request) {
        return approvalService.remind(principal(request), instanceId, requestId(request));
    }

    @PostMapping("/tasks/{taskId}/transfer")
    ApprovalService.Instance transfer(@PathVariable UUID taskId, @Valid @RequestBody TransferRequest body,
            HttpServletRequest request) {
        return approvalService.transfer(principal(request), taskId, body.toUserId(), body.reason(), requestId(request));
    }

    @PostMapping("/tasks/{taskId}/return")
    ApprovalService.Instance returnToPrevious(@PathVariable UUID taskId, @Valid @RequestBody ReturnRequest body,
            HttpServletRequest request) {
        return approvalService.returnToPrevious(principal(request), taskId, body.reason(), body.confirmation(),
                requestId(request));
    }

    @PostMapping("/tasks/{taskId}/countersign")
    ApprovalService.Instance countersign(@PathVariable UUID taskId, @Valid @RequestBody CountersignRequest body,
            HttpServletRequest request) {
        return approvalService.countersign(principal(request), taskId, body.userId(), body.reason(), requestId(request));
    }

    private AuthPrincipal principal(HttpServletRequest request) { return AuthContext.require(request); }
    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }

    public record DefinitionRequest(@NotBlank @Size(max = 120) String name,
            @NotNull @Size(max = 500) String description,
            @NotNull @Size(min = 1, max = 50) List<ApprovalService.FormField> fields,
            @NotNull @Size(min = 1, max = 20) List<ApprovalService.FlowStep> steps,
            @NotNull @Size(max = 100) List<UUID> watcherUserIds) {
        ApprovalService.DefinitionDraft toDraft() {
            return new ApprovalService.DefinitionDraft(name, description, fields, steps, watcherUserIds);
        }
    }
    public record Confirmation(@NotBlank String confirmation) { }
    public record SubmitRequest(@NotNull UUID definitionId, @NotBlank @Size(max = 200) String title,
            @NotNull Map<String, Object> formData, @Size(max = 10) List<UUID> fileIds) { }
    public record DecisionRequest(@NotBlank String decision, @NotBlank @Size(max = 1000) String opinion) { }
    public record WithdrawRequest(@NotBlank @Size(max = 1000) String reason, @NotBlank String confirmation) { }
    public record TransferRequest(@NotNull UUID toUserId, @NotBlank @Size(max = 1000) String reason) { }
    public record ReturnRequest(@NotBlank @Size(max = 1000) String reason, @NotBlank String confirmation) { }
    public record CountersignRequest(@NotNull UUID userId, @NotBlank @Size(max = 1000) String reason) { }
}
