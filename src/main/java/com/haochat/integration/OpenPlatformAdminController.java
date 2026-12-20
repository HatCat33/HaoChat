package com.haochat.integration;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/open-platform/admin")
public class OpenPlatformAdminController {
    private final OpenPlatformService service;

    public OpenPlatformAdminController(OpenPlatformService service) {
        this.service = service;
    }

    @GetMapping("/applications")
    List<OpenPlatformService.ApplicationView> applications(HttpServletRequest request) {
        return service.applications(actor(request));
    }

    @PostMapping("/applications")
    @ResponseStatus(HttpStatus.CREATED)
    OpenPlatformService.CreatedApplication create(@Valid @RequestBody ApplicationRequest body,
            HttpServletRequest request) {
        return service.createApplication(actor(request), body.displayName(), body.scopes(), body.ipAllowlist(),
                body.appRateLimitPerMinute(), body.tenantRateLimitPerMinute(), body.credentialExpiresAt(),
                requestId(request));
    }

    @PatchMapping("/applications/{applicationId}")
    OpenPlatformService.ApplicationView update(@PathVariable UUID applicationId,
            @Valid @RequestBody ApplicationUpdateRequest body, HttpServletRequest request) {
        return service.updateApplication(actor(request), applicationId, body.displayName(), body.status(),
                body.scopes(), body.ipAllowlist(), body.appRateLimitPerMinute(),
                body.tenantRateLimitPerMinute(), requestId(request));
    }

    @PostMapping("/applications/{applicationId}/credentials/rotate")
    OpenPlatformService.CredentialSecret rotate(@PathVariable UUID applicationId,
            @RequestBody(required = false) CredentialRequest body, HttpServletRequest request) {
        return service.rotateCredential(actor(request), applicationId, body == null ? null : body.expiresAt(),
                requestId(request));
    }

    @PostMapping("/applications/{applicationId}/credentials/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID applicationId, HttpServletRequest request) {
        service.revokeCredentials(actor(request), applicationId, requestId(request));
    }

    @GetMapping("/applications/{applicationId}/webhooks")
    List<OpenPlatformService.WebhookSubscription> webhooks(@PathVariable UUID applicationId,
            HttpServletRequest request) {
        return service.webhooks(actor(request), applicationId);
    }

    @PostMapping("/applications/{applicationId}/webhooks")
    @ResponseStatus(HttpStatus.CREATED)
    OpenPlatformService.WebhookCreated createWebhook(@PathVariable UUID applicationId,
            @Valid @RequestBody WebhookRequest body, HttpServletRequest request) {
        return service.createWebhook(actor(request), applicationId, body.eventType(), body.endpointUrl(),
                body.maxAttempts(), requestId(request));
    }

    @PatchMapping("/applications/{applicationId}/webhooks/{subscriptionId}")
    OpenPlatformService.WebhookSubscription updateWebhook(@PathVariable UUID applicationId,
            @PathVariable UUID subscriptionId, @Valid @RequestBody WebhookUpdateRequest body,
            HttpServletRequest request) {
        return service.updateWebhook(actor(request), applicationId, subscriptionId, body.status(),
                requestId(request));
    }

    @PostMapping("/applications/{applicationId}/webhooks/{subscriptionId}/secret/rotate")
    OpenPlatformService.WebhookCreated rotateWebhookSecret(@PathVariable UUID applicationId,
            @PathVariable UUID subscriptionId, HttpServletRequest request) {
        return service.rotateWebhookSecret(actor(request), applicationId, subscriptionId, requestId(request));
    }

    @GetMapping("/webhook-deliveries")
    List<OpenPlatformService.WebhookDelivery> deliveries(@RequestParam(required = false) String status,
            @RequestParam(defaultValue = "100") int limit, HttpServletRequest request) {
        return service.deliveries(actor(request), status, limit);
    }

    @PostMapping("/webhook-deliveries/{deliveryId}/replay")
    OpenPlatformService.WebhookDelivery replay(@PathVariable UUID deliveryId, HttpServletRequest request) {
        return service.replay(actor(request), deliveryId, requestId(request));
    }

    @PostMapping("/applications/{applicationId}/bot")
    OpenPlatformService.BotIdentity bindBot(@PathVariable UUID applicationId,
            @Valid @RequestBody BotRequest body, HttpServletRequest request) {
        return service.bindBot(actor(request), applicationId, body.displayName(), requestId(request));
    }

    @PostMapping("/applications/{applicationId}/bot/installations")
    @ResponseStatus(HttpStatus.CREATED)
    OpenPlatformService.BotInstallation installBot(@PathVariable UUID applicationId,
            @Valid @RequestBody BotInstallationRequest body, HttpServletRequest request) {
        return service.installBot(actor(request), applicationId, body.targetType(), body.targetId(),
                requestId(request));
    }

    @GetMapping("/applications/{applicationId}/bot/installations")
    List<OpenPlatformService.BotInstallation> botInstallations(@PathVariable UUID applicationId,
            HttpServletRequest request) {
        return service.botInstallations(actor(request), applicationId);
    }

    @DeleteMapping("/applications/{applicationId}/bot/installations/{installationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeBot(@PathVariable UUID applicationId, @PathVariable UUID installationId,
            HttpServletRequest request) {
        service.removeBot(actor(request), applicationId, installationId, requestId(request));
    }

    @GetMapping("/audit")
    List<OpenPlatformService.AuditEvent> audit(@RequestParam(defaultValue = "100") int limit,
            HttpServletRequest request) {
        return service.audit(actor(request), limit);
    }

    private AuthPrincipal actor(HttpServletRequest request) { return AuthContext.require(request); }
    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }

    public record ApplicationRequest(@NotBlank @Size(max = 120) String displayName,
            @NotEmpty List<@NotBlank String> scopes, @NotEmpty List<@NotBlank String> ipAllowlist,
            @Min(1) @Max(10000) int appRateLimitPerMinute,
            @Min(1) @Max(100000) int tenantRateLimitPerMinute, Instant credentialExpiresAt) { }
    public record ApplicationUpdateRequest(@NotBlank @Size(max = 120) String displayName,
            @NotBlank String status, @NotEmpty List<@NotBlank String> scopes,
            @NotEmpty List<@NotBlank String> ipAllowlist,
            @Min(1) @Max(10000) int appRateLimitPerMinute,
            @Min(1) @Max(100000) int tenantRateLimitPerMinute) { }
    public record CredentialRequest(Instant expiresAt) { }
    public record WebhookRequest(@NotBlank String eventType, @NotBlank @Size(max = 2048) String endpointUrl,
            @Min(1) @Max(10) int maxAttempts) { }
    public record WebhookUpdateRequest(@NotBlank String status) { }
    public record BotRequest(@NotBlank @Size(max = 100) String displayName) { }
    public record BotInstallationRequest(@NotBlank String targetType, @NotNull UUID targetId) { }
}
