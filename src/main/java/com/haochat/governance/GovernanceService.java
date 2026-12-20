package com.haochat.governance;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.api.IdentityAdministration;
import com.haochat.shared.audit.AuditLogPort.AuditEntry;
import com.haochat.shared.audit.AuditLogPort;
import com.haochat.shared.audit.AuditQueryPort;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Stable application port; database implementation lives in the module infrastructure package. */
public abstract class GovernanceService {
    public abstract Dashboard enterpriseDashboard(AuthPrincipal actor);

    public abstract Dashboard platformDashboard(AuthPrincipal actor);

    public abstract Dashboard operationsDashboard(AuthPrincipal actor);

    public abstract Access access(AuthPrincipal actor);

    public abstract Access bootstrapPlatformOperator(AuthPrincipal actor, String reason, String requestId);

    public abstract List<TenantSummary> tenants(AuthPrincipal actor);

    public abstract List<GovernanceUser> governanceUsers(AuthPrincipal actor, UUID tenantId);

    public abstract GovernanceUser grantRole(AuthPrincipal actor, UUID userId, String role, String reason,
                Instant expiresAt, String confirmation, String requestId);

    public abstract GovernanceUser revokeRole(AuthPrincipal actor, UUID userId, String role, String reason,
                String confirmation, String requestId);

    public abstract TenantSummary updateTenantStatus(AuthPrincipal actor, UUID tenantId, String status, String reason,
                String confirmation, String requestId);

    public abstract List<FeatureFlag> featureFlags(AuthPrincipal actor);

    public abstract FeatureFlag upsertFeatureFlag(AuthPrincipal actor, String key, String scopeType, UUID tenantId,
                UUID userId, boolean enabled, String owner, String reason, Instant effectiveAt, Instant expiresAt,
                String requestId);

    public abstract FlagResolution resolveFlag(AuthPrincipal actor, String key);

    public abstract TemporaryAccess createTemporaryAccess(AuthPrincipal actor, UUID tenantId, String incidentNumber,
                String reason, int minutes, String confirmation, String requestId);

    public abstract List<RiskAlert> scanAlerts(AuthPrincipal actor, String requestId);

    public abstract List<RiskAlert> alerts(AuthPrincipal actor, String status);

    public abstract RiskAlert handleAlert(AuthPrincipal actor, UUID alertId, String status, String resolution,
                String confirmation, String requestId);

    public RiskAlert handleAlert(AuthPrincipal actor, UUID alertId, String status, String resolution,
                String confirmation, String idempotencyKey, String requestId) {
        return handleAlert(actor, alertId, status, resolution, confirmation, requestId);
    }

    public abstract List<AuditRecord> auditSearch(AuthPrincipal actor, UUID tenantId, String eventType, int limit);

    public abstract void auditIntegrationConfigurationAccess(AuthPrincipal actor, String requestId);

    public abstract void auditMobileSummaryAccess(AuthPrincipal actor, String domain, int page, int size,
                String requestId);

    public record Dashboard(String domain, long tenantCount, long activeUsers, long messages, long files,
                long approvals, long clockRecords, long openAlerts, Instant generatedAt) { }

    public record Access(boolean enterpriseAdmin, boolean platformOperator, boolean operations,
                boolean securityAuditor, boolean trustedDevice) { }

    public record TenantSummary(UUID id, String code, String name, String status, int userCount, Instant createdAt) { }

    public record GovernanceUser(UUID id, UUID tenantId, String tenantCode, String tenantName, String username,
                String displayName, String status, List<String> roles) { }

    public record FeatureFlag(UUID id, String key, String scopeType, UUID tenantId, UUID userId, boolean enabled,
                String owner, String reason, Instant effectiveAt, Instant expiresAt, Instant updatedAt) { }

    public record FlagResolution(String key, boolean enabled, List<String> sources, String reason) { }

    public record TemporaryAccess(UUID id, UUID tenantId, String incidentNumber, boolean metadataOnly,
                Instant expiresAt, Instant revokedAt) { }

    public record RiskAlert(UUID id, UUID tenantId, String type, String severity, String title, String summary,
                String status, int occurrenceCount, Instant firstSeenAt, Instant lastSeenAt, UUID handledBy,
                String resolution, Instant handledAt) { }

    public record AuditRecord(UUID id, UUID tenantId, UUID actorUserId, String eventType, String targetType,
                String targetId, String requestId, Instant createdAt) { }
}
