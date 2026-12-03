package com.haochat.shared.audit.infrastructure;

import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.audit.AuditLogPort;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JdbcAuditLogRepository implements AuditLogPort {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public JdbcAuditLogRepository(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public void append(AuthPrincipal actor, String eventType, String targetType, String targetId, String requestId) {
        append(new AuditEntry(actor.tenantId(), actor.userId(), actor.deviceId(), actor.sessionId(), eventType,
                targetType, targetId, requestId));
    }

    @Override
    public void append(AuthPrincipal actor, String eventType, String targetType, String targetId, String requestId,
            Map<String, ?> metadata) {
        append(new AuditEntry(actor.tenantId(), actor.userId(), actor.deviceId(), actor.sessionId(), eventType,
                targetType, targetId, requestId, metadata));
    }

    @Override
    public void append(AuditEntry entry) {
        try {
            jdbc.update("""
                    INSERT INTO audit_events
                        (id, tenant_id, actor_user_id, device_id, session_id, event_type, target_type,
                         target_id, request_id, metadata)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                    """, UUID.randomUUID(), entry.tenantId(), entry.actorUserId(), entry.deviceId(),
                    entry.sessionId(), entry.eventType(), entry.targetType(), entry.targetId(), entry.requestId(),
                    objectMapper.writeValueAsString(entry.metadata() == null ? Map.of() : entry.metadata()));
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("审计元数据无法序列化", exception);
        }
    }
}
