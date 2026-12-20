package com.haochat.shared.audit.infrastructure;

import com.haochat.shared.audit.AuditQueryPort;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcAuditQueryRepository implements AuditQueryPort {
    private final JdbcTemplate jdbc;

    public JdbcAuditQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<AuditRecord> organizationEvents(UUID tenantId, int limit) {
        return jdbc.query("""
                SELECT id, tenant_id, actor_user_id, event_type, target_type, target_id, request_id, created_at
                FROM audit_events
                WHERE tenant_id = ? AND (event_type LIKE 'ORGANIZATION_%' OR event_type LIKE 'DEPARTMENT_%'
                    OR event_type LIKE 'POSITION_%' OR event_type = 'MEMBER_ORGANIZATION_UPDATED')
                ORDER BY created_at DESC, id DESC LIMIT ?
                """, this::record, tenantId, limit);
    }

    @Override
    public List<AuditRecord> documentEvents(UUID tenantId, int limit) {
        return jdbc.query("""
                SELECT id, tenant_id, actor_user_id, event_type, target_type, target_id, request_id, created_at
                FROM audit_events
                WHERE tenant_id = ? AND (event_type LIKE 'DOCUMENT_%' OR event_type LIKE 'FILE_%'
                    OR event_type = 'TENANT_FILE_POLICY_CHANGED')
                ORDER BY created_at DESC, id DESC LIMIT ?
                """, this::record, tenantId, limit);
    }

    @Override
    public List<AuditRecord> search(UUID tenantId, String eventType, int limit) {
        return jdbc.query("""
                SELECT id, tenant_id, actor_user_id, event_type, target_type, target_id, request_id, created_at
                FROM audit_events WHERE (?::uuid IS NULL OR tenant_id = ?)
                  AND (?::varchar IS NULL OR event_type = ?) ORDER BY created_at DESC, id DESC LIMIT ?
                """, this::record, tenantId, tenantId, eventType, eventType, limit);
    }

    @Override
    public List<RiskCandidate> recentRiskCandidates() {
        return jdbc.query("""
                SELECT e.id, e.tenant_id, e.event_type, e.actor_user_id, e.target_id, e.created_at
                FROM audit_events e WHERE e.created_at > CURRENT_TIMESTAMP - INTERVAL '24 hours'
                  AND (e.event_type LIKE '%ACCESS_DENIED%' OR e.event_type LIKE '%PURGED%'
                       OR e.event_type LIKE '%STATUS_CHANGED%' OR e.event_type LIKE '%EXPORTED%'
                       OR e.event_type IN ('GOVERNANCE_PLATFORM_OPERATOR_BOOTSTRAPPED',
                           'GOVERNANCE_ROLE_GRANTED', 'TEMPORARY_TENANT_METADATA_ACCESS_GRANTED')
                       OR (e.event_type = 'LOGIN_FAILED' AND (SELECT COUNT(*) FROM audit_events x
                           WHERE x.event_type = 'LOGIN_FAILED'
                             AND x.created_at > CURRENT_TIMESTAMP - INTERVAL '15 minutes'
                             AND x.tenant_id IS NOT DISTINCT FROM e.tenant_id
                             AND x.target_id IS NOT DISTINCT FROM e.target_id) >= 5)
                       OR (e.event_type = 'FILE_DOWNLOAD' AND (SELECT COUNT(*) FROM audit_events x
                           WHERE x.event_type = 'FILE_DOWNLOAD'
                             AND x.created_at > CURRENT_TIMESTAMP - INTERVAL '10 minutes'
                             AND x.tenant_id IS NOT DISTINCT FROM e.tenant_id
                             AND x.actor_user_id IS NOT DISTINCT FROM e.actor_user_id) >= 10)
                       OR (e.event_type = 'MESSAGE_FORWARDED' AND (SELECT COALESCE(SUM(
                               CASE WHEN (x.metadata->>'sourceCount') ~ '^[0-9]+$'
                                    THEN (x.metadata->>'sourceCount')::integer ELSE 0 END), 0)
                           FROM audit_events x WHERE x.event_type = 'MESSAGE_FORWARDED'
                             AND x.created_at > CURRENT_TIMESTAMP - INTERVAL '10 minutes'
                             AND x.tenant_id IS NOT DISTINCT FROM e.tenant_id
                             AND x.actor_user_id IS NOT DISTINCT FROM e.actor_user_id) >= 20))
                ORDER BY e.created_at DESC LIMIT 1000
                """, (rs, row) -> new RiskCandidate(rs.getObject("id", UUID.class),
                        rs.getObject("tenant_id", UUID.class), rs.getString("event_type"),
                        rs.getObject("actor_user_id", UUID.class), rs.getString("target_id"),
                        rs.getTimestamp("created_at").toInstant()));
    }

    private AuditRecord record(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new AuditRecord(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getObject("actor_user_id", UUID.class), rs.getString("event_type"),
                rs.getString("target_type"), rs.getString("target_id"), rs.getString("request_id"),
                rs.getTimestamp("created_at").toInstant());
    }
}
