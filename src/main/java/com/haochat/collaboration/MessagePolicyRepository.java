package com.haochat.collaboration;

import com.haochat.identity.AuthPrincipal;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
import java.time.LocalDate;
import java.util.UUID;

public interface MessagePolicyRepository extends MessagePolicyReader {
    Optional<MessagePolicyController.Policy> find(UUID tenantId);
    void save(UUID tenantId, UUID updatedBy, MessagePolicyController.PolicyRequest policy);
    UUID startManualRetention(UUID tenantId, UUID requestedBy, Instant cutoff);
    Optional<UUID> startScheduledRetention(UUID tenantId, LocalDate scheduledFor, Instant cutoff);
    List<RetentionTarget> automaticRetentionTargets();
    void completeRetention(UUID runId, int directMessages, int groupMessages);
    void failRetention(UUID runId, String failureCode);

    record RetentionTarget(UUID tenantId, int retentionDays) { }
}
