package com.haochat.collaboration.infrastructure;

import com.haochat.collaboration.MessagePolicyController;
import com.haochat.collaboration.MessagePolicyRepository;
import com.haochat.collaboration.MessagePolicyReader;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcMessagePolicyRepository implements MessagePolicyRepository {
    private final JdbcTemplate jdbc;
    public JdbcMessagePolicyRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<MessagePolicyController.Policy> find(UUID tenantId) {
        return jdbc.query("""
                SELECT recall_minutes, edit_enabled, edit_minutes, retention_days,
                       notification_preview_enabled, sensitive_screen_capture_blocked,
                       dynamic_watermark_enabled, updated_at
                FROM tenant_message_policies WHERE tenant_id = ?
                """, (rs, row) -> new MessagePolicyController.Policy(rs.getInt("recall_minutes"),
                        rs.getBoolean("edit_enabled"), rs.getInt("edit_minutes"), rs.getInt("retention_days"),
                        rs.getBoolean("notification_preview_enabled"),
                        rs.getBoolean("sensitive_screen_capture_blocked"),
                        rs.getBoolean("dynamic_watermark_enabled"),
                        rs.getTimestamp("updated_at").toInstant()), tenantId).stream().findFirst();
    }

    @Override
    public MessagePolicyReader.Policy behaviorFor(UUID tenantId) {
        return find(tenantId)
                .map(policy -> new MessagePolicyReader.Policy(policy.recallMinutes(), policy.editEnabled(),
                        policy.editMinutes(), policy.notificationPreviewEnabled(),
                        policy.sensitiveScreenCaptureBlocked(), policy.dynamicWatermarkEnabled()))
                .orElseGet(MessagePolicyReader.Policy::defaults);
    }

    @Override
    public void save(UUID tenantId, UUID updatedBy, MessagePolicyController.PolicyRequest body) {
        jdbc.update("""
                INSERT INTO tenant_message_policies
                    (tenant_id, recall_minutes, edit_enabled, edit_minutes, retention_days,
                     notification_preview_enabled, sensitive_screen_capture_blocked,
                     dynamic_watermark_enabled, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id) DO UPDATE SET recall_minutes = EXCLUDED.recall_minutes,
                  edit_enabled = EXCLUDED.edit_enabled, edit_minutes = EXCLUDED.edit_minutes,
                  retention_days = EXCLUDED.retention_days,
                  notification_preview_enabled = EXCLUDED.notification_preview_enabled,
                  sensitive_screen_capture_blocked = EXCLUDED.sensitive_screen_capture_blocked,
                  dynamic_watermark_enabled = EXCLUDED.dynamic_watermark_enabled,
                  updated_by = EXCLUDED.updated_by, updated_at = CURRENT_TIMESTAMP
                """, tenantId, body.recallMinutes(), body.editEnabled(), body.editMinutes(), body.retentionDays(),
                body.notificationPreviewEnabled(), body.sensitiveScreenCaptureBlocked(),
                body.dynamicWatermarkEnabled(), updatedBy);
    }

    @Override
    public UUID startManualRetention(UUID tenantId, UUID requestedBy, Instant cutoff) {
        UUID runId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO message_retention_runs
                    (id, tenant_id, requested_by, cutoff_at, status, trigger_type)
                VALUES (?, ?, ?, ?, 'RUNNING', 'MANUAL')
                """, runId, tenantId, requestedBy, Timestamp.from(cutoff));
        return runId;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public Optional<UUID> startScheduledRetention(UUID tenantId, LocalDate scheduledFor, Instant cutoff) {
        UUID runId = UUID.randomUUID();
        int inserted = jdbc.update("""
                INSERT INTO message_retention_runs
                    (id, tenant_id, requested_by, cutoff_at, status, trigger_type, scheduled_for)
                VALUES (?, ?, NULL, ?, 'RUNNING', 'SCHEDULED', ?)
                ON CONFLICT (tenant_id, scheduled_for) WHERE trigger_type = 'SCHEDULED' DO NOTHING
                """, runId, tenantId, Timestamp.from(cutoff), scheduledFor);
        return inserted == 1 ? Optional.of(runId) : Optional.empty();
    }

    @Override
    public List<RetentionTarget> automaticRetentionTargets() {
        return jdbc.query("""
                SELECT t.id tenant_id, COALESCE(p.retention_days, 365) retention_days
                FROM identity_tenant_projection t LEFT JOIN tenant_message_policies p ON p.tenant_id = t.id
                WHERE t.status = 'ACTIVE' ORDER BY t.id
                """, (rs, row) -> new RetentionTarget(rs.getObject("tenant_id", UUID.class),
                        rs.getInt("retention_days")));
    }

    @Override
    public void completeRetention(UUID runId, int directMessages, int groupMessages) {
        jdbc.update("""
                UPDATE message_retention_runs SET direct_messages_redacted = ?, group_messages_redacted = ?,
                    status = 'COMPLETED', completed_at = CURRENT_TIMESTAMP WHERE id = ?
                """, directMessages, groupMessages, runId);
    }

    @Override
    public void failRetention(UUID runId, String failureCode) {
        jdbc.update("""
                UPDATE message_retention_runs SET status = 'FAILED', failure_code = ?,
                    completed_at = CURRENT_TIMESTAMP WHERE id = ?
                """, failureCode == null ? "UNKNOWN" : failureCode.substring(0, Math.min(80, failureCode.length())),
                runId);
    }
}
