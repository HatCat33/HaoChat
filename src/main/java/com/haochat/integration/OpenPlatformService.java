package com.haochat.integration;

import com.haochat.identity.AuthPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Stable open-platform application port; JDBC implementation remains in infrastructure. */
public abstract class OpenPlatformService {
    public abstract CreatedApplication createApplication(AuthPrincipal actor, String displayName, List<String> scopes,
            List<String> ipAllowlist, int appRateLimit, int tenantRateLimit, Instant credentialExpiresAt,
            String requestId);
    public abstract List<ApplicationView> applications(AuthPrincipal actor);
    public abstract ApplicationView updateApplication(AuthPrincipal actor, UUID applicationId, String displayName,
            String status, List<String> scopes, List<String> ipAllowlist, int appRateLimit, int tenantRateLimit,
            String requestId);
    public abstract CredentialSecret rotateCredential(AuthPrincipal actor, UUID applicationId, Instant expiresAt,
            String requestId);
    public abstract void revokeCredentials(AuthPrincipal actor, UUID applicationId, String requestId);
    public abstract TokenResponse issueToken(UUID applicationId, String secret, String sourceIp, String requestId);
    public abstract MachinePrincipal resolveToken(String token, String sourceIp, String requestId);
    public abstract RateLimitDecision consumeRateLimit(MachinePrincipal principal);
    public abstract WebhookCreated createWebhook(AuthPrincipal actor, UUID applicationId, String eventType,
            String endpointUrl, int maxAttempts, String requestId);
    public abstract List<WebhookSubscription> webhooks(AuthPrincipal actor, UUID applicationId);
    public abstract WebhookSubscription updateWebhook(AuthPrincipal actor, UUID applicationId, UUID subscriptionId,
            String status, String requestId);
    public abstract WebhookCreated rotateWebhookSecret(AuthPrincipal actor, UUID applicationId,
            UUID subscriptionId, String requestId);
    public abstract List<WebhookDelivery> deliveries(AuthPrincipal actor, String status, int limit);
    public abstract WebhookDelivery replay(AuthPrincipal actor, UUID deliveryId, String requestId);
    public abstract BotIdentity bindBot(AuthPrincipal actor, UUID applicationId, String displayName, String requestId);
    public abstract BotInstallation installBot(AuthPrincipal actor, UUID applicationId, String targetType,
            UUID targetId, String requestId);
    public abstract List<BotInstallation> botInstallations(AuthPrincipal actor, UUID applicationId);
    public abstract void removeBot(AuthPrincipal actor, UUID applicationId, UUID installationId, String requestId);
    public abstract BotMessageResult sendBotText(MachinePrincipal principal, String targetType, UUID targetId,
            String idempotencyKey, String content, String requestId);
    public abstract List<AuditEvent> audit(AuthPrincipal actor, int limit);

    public record ApplicationView(UUID id, UUID ownerUserId, String displayName, String status, Set<String> scopes,
            List<String> ipAllowlist, int appRateLimitPerMinute, int tenantRateLimitPerMinute,
            Instant lastUsedAt, String lastUsedIp, List<CredentialView> credentials, Instant createdAt) { }
    public record CredentialView(UUID id, String prefix, String status, Instant expiresAt, Instant lastUsedAt,
            String lastUsedIp, Instant createdAt, Instant revokedAt) { }
    public record CreatedApplication(ApplicationView application, String clientSecret) { }
    public record CredentialSecret(UUID credentialId, String clientSecret, Instant expiresAt) { }
    public record TokenResponse(String accessToken, String tokenType, Instant expiresAt, Set<String> scopes) { }
    public record RateLimitDecision(boolean allowed, int appLimit, int tenantLimit, int retryAfterSeconds) { }
    public record WebhookCreated(WebhookSubscription subscription, String signingSecret) { }
    public record WebhookSubscription(UUID id, UUID applicationId, String eventType, String eventVersion,
            String endpointUrl, String status, int maxAttempts, int signingSecretVersion, Instant createdAt) { }
    public record WebhookDelivery(UUID id, UUID applicationId, UUID subscriptionId, UUID eventId, String eventType,
            String eventVersion, String idempotencyKey, String status, int attemptCount, Instant nextAttemptAt,
            String lastFailureCode, UUID replayOf, Instant createdAt, Instant completedAt,
            List<WebhookAttempt> attempts) { }
    public record WebhookAttempt(int attemptNo, Instant attemptedAt, Instant completedAt, Integer httpStatus,
            String failureCode, long durationMs) { }
    public record BotIdentity(UUID applicationId, UUID botUserId, String displayName, String status,
            Instant createdAt) { }
    public record BotInstallation(UUID id, UUID applicationId, UUID botUserId, String targetType, UUID targetId,
            String status, Instant installedAt, Instant removedAt) { }
    public record BotMessageResult(UUID messageId, UUID clientMessageId, String targetType, UUID targetId,
            String senderType, boolean duplicate) { }
    public record AuditEvent(UUID id, String actorKind, UUID actorId, UUID applicationId, String eventType,
            String targetType, String targetId, String requestId, String sourceIp, String metadata, Instant createdAt) { }
}
