package com.haochat.collaboration;

import com.haochat.group.api.GroupMessageCollaboration;
import com.haochat.identity.AuthPrincipal;
import com.haochat.messaging.api.DirectMessageCollaboration;
import com.haochat.shared.audit.AuditLogPort;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MessageRetentionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MessageRetentionService.class);

    private final MessagePolicyRepository policies;
    private final DirectMessageCollaboration direct;
    private final GroupMessageCollaboration group;
    private final AuditLogPort auditLog;
    private final TransactionTemplate transactions;
    private final Clock clock;

    @Autowired
    public MessageRetentionService(MessagePolicyRepository policies, DirectMessageCollaboration direct,
            GroupMessageCollaboration group, AuditLogPort auditLog, TransactionTemplate transactions) {
        this(policies, direct, group, auditLog, transactions, Clock.systemUTC());
    }

    MessageRetentionService(MessagePolicyRepository policies, DirectMessageCollaboration direct,
            GroupMessageCollaboration group, AuditLogPort auditLog, TransactionTemplate transactions, Clock clock) {
        this.policies = policies;
        this.direct = direct;
        this.group = group;
        this.auditLog = auditLog;
        this.transactions = transactions;
        this.clock = clock;
    }

    public Result runManual(AuthPrincipal actor, String requestId) {
        MessagePolicyController.Policy policy = policies.find(actor.tenantId())
                .orElse(MessagePolicyController.Policy.defaults());
        Instant cutoff = clock.instant().minus(policy.retentionDays(), ChronoUnit.DAYS);
        UUID runId = transactions.execute(status ->
                policies.startManualRetention(actor.tenantId(), actor.userId(), cutoff));
        return executeManaged(actor.tenantId(), actor.userId(), actor, cutoff, runId, requestId);
    }

    @Scheduled(cron = "${haochat.retention.cron:0 30 2 * * *}", zone = "${haochat.retention.zone:Asia/Shanghai}")
    public void runScheduled() {
        LocalDate scheduledFor = LocalDate.now(clock);
        for (MessagePolicyRepository.RetentionTarget target : policies.automaticRetentionTargets()) {
            try {
                Instant cutoff = clock.instant().minus(target.retentionDays(), ChronoUnit.DAYS);
                policies.startScheduledRetention(target.tenantId(), scheduledFor, cutoff)
                        .ifPresent(runId -> executeManaged(target.tenantId(), null, null, cutoff, runId,
                                "retention-" + scheduledFor));
            } catch (RuntimeException exception) {
                LOGGER.error("Scheduled message retention failed tenantId={} error={}", target.tenantId(),
                        exception.getClass().getSimpleName());
            }
        }
    }

    private Result executeManaged(UUID tenantId, UUID requestedBy, AuthPrincipal actor, Instant cutoff, UUID runId,
            String requestId) {
        try {
            return transactions.execute(status -> {
                int directCount = direct.redactExpired(tenantId, cutoff);
                int groupCount = group.redactExpired(tenantId, cutoff);
                policies.completeRetention(runId, directCount, groupCount);
                auditLog.append(new AuditLogPort.AuditEntry(tenantId, requestedBy,
                        actor == null ? null : actor.deviceId(), actor == null ? null : actor.sessionId(),
                        "MESSAGE_RETENTION_COMPLETED", "MESSAGE_POLICY", runId.toString(), requestId,
                        java.util.Map.of("directMessagesRedacted", directCount,
                                "groupMessagesRedacted", groupCount)));
                return new Result(runId, cutoff, directCount, groupCount, "COMPLETED");
            });
        } catch (RuntimeException exception) {
            transactions.executeWithoutResult(status ->
                    policies.failRetention(runId, exception.getClass().getSimpleName()));
            throw exception;
        }
    }

    public record Result(UUID id, Instant cutoffAt, int directMessagesRedacted,
            int groupMessagesRedacted, String status) { }
}
