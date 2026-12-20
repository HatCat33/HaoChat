package com.haochat.messaging.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Repository
public class RealtimeOutboxStore {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public RealtimeOutboxStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public List<ClaimedEvent> claim(String instanceId, int batchSize, Duration lockDuration) {
        return jdbc.query("""
                WITH candidates AS (
                    SELECT id FROM realtime_outbox_events
                    WHERE (status = 'PENDING' AND next_attempt_at <= CURRENT_TIMESTAMP)
                       OR (status = 'PROCESSING' AND locked_until < CURRENT_TIMESTAMP)
                    ORDER BY created_at, id
                    FOR UPDATE SKIP LOCKED
                    LIMIT ?
                )
                UPDATE realtime_outbox_events event
                SET status = 'PROCESSING', locked_by = ?,
                    locked_until = CURRENT_TIMESTAMP + (? * INTERVAL '1 millisecond')
                FROM candidates WHERE event.id = candidates.id
                RETURNING event.id, event.tenant_id, event.target_user_id, event.event_type,
                          event.event_version, event.payload_json::text, event.created_at, event.attempt_count
                """, (rs, rowNum) -> map(rs), batchSize, instanceId, lockDuration.toMillis());
    }

    public boolean markPublished(UUID eventId, String instanceId) {
        return jdbc.update("""
                UPDATE realtime_outbox_events
                SET status = 'PUBLISHED', published_at = CURRENT_TIMESTAMP,
                    locked_by = NULL, locked_until = NULL, last_failure_code = NULL
                WHERE id = ? AND status = 'PROCESSING' AND locked_by = ? AND locked_until > clock_timestamp()
                """, eventId, instanceId) == 1;
    }

    public boolean reschedule(UUID eventId, String instanceId, String failureCode, Instant nextAttemptAt) {
        return jdbc.update("""
                UPDATE realtime_outbox_events
                SET status = 'PENDING', attempt_count = attempt_count + 1, next_attempt_at = ?,
                    locked_by = NULL, locked_until = NULL, last_failure_code = ?
                WHERE id = ? AND status = 'PROCESSING' AND locked_by = ? AND locked_until > clock_timestamp()
                """, java.sql.Timestamp.from(nextAttemptAt), failureCode, eventId, instanceId) == 1;
    }

    private ClaimedEvent map(ResultSet rs) throws SQLException {
        try {
            return new ClaimedEvent(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                    rs.getObject("target_user_id", UUID.class), rs.getString("event_type"),
                    rs.getInt("event_version"), objectMapper.readTree(rs.getString("payload_json")),
                    rs.getTimestamp("created_at").toInstant(), rs.getInt("attempt_count"));
        } catch (Exception exception) {
            throw new SQLException("Invalid realtime outbox payload", exception);
        }
    }

    public record ClaimedEvent(UUID id, UUID tenantId, UUID targetUserId, String type, int version,
            tools.jackson.databind.JsonNode payload, Instant createdAt, int attemptCount) {
        RealtimeEnvelope envelope() {
            return new RealtimeEnvelope(id, tenantId, targetUserId, type, version, createdAt, payload);
        }
    }
}
