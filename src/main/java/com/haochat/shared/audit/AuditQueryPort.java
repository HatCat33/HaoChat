package com.haochat.shared.audit;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Stable read contract for audit consumers; the audit module owns the physical storage schema. */
public interface AuditQueryPort {
    List<AuditRecord> organizationEvents(UUID tenantId, int limit);

    List<AuditRecord> documentEvents(UUID tenantId, int limit);

    List<AuditRecord> search(UUID tenantId, String eventType, int limit);

    List<RiskCandidate> recentRiskCandidates();

    record AuditRecord(UUID id, UUID tenantId, UUID actorUserId, String eventType, String targetType,
            String targetId, String requestId, Instant createdAt) { }

    record RiskCandidate(UUID id, UUID tenantId, String eventType, UUID actorUserId, String targetId,
            Instant createdAt) { }
}
