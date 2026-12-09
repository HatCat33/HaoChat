package com.haochat.messaging.infrastructure;

import com.haochat.messaging.api.LocalRealtimeDelivery;
import com.haochat.messaging.api.RealtimePublisher;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class JdbcRealtimeOutboxPublisher implements RealtimePublisher {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final LocalRealtimeDelivery localDelivery;

    public JdbcRealtimeOutboxPublisher(JdbcTemplate jdbc, ObjectMapper objectMapper,
            LocalRealtimeDelivery localDelivery) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.localDelivery = localDelivery;
    }

    @Override
    public void publish(UUID tenantId, UUID userId, String type, Object payload, String idempotencyKey) {
        requireValid(tenantId, userId, type, idempotencyKey);
        UUID eventId = UUID.randomUUID();
        Instant createdAt = Instant.now();
        JsonNode payloadNode = objectMapper.valueToTree(payload);
        int inserted;
        try {
            inserted = jdbc.update("""
                    INSERT INTO realtime_outbox_events
                        (id, tenant_id, target_user_id, event_type, event_version, payload_json, idempotency_key)
                    VALUES (?, ?, ?, ?, 1, CAST(? AS jsonb), ?) ON CONFLICT (tenant_id, idempotency_key) DO NOTHING
                    """, eventId, tenantId, userId, type, objectMapper.writeValueAsString(payloadNode), idempotencyKey);
        } catch (DuplicateKeyException exception) {
            inserted = 0;
        } catch (DataIntegrityViolationException exception) {
            throw exception;
        }
        if (inserted == 1) {
            afterCommit(() -> localDelivery.deliver(eventId, tenantId, userId, type, payloadNode));
        }
    }

    private void requireValid(UUID tenantId, UUID userId, String type, String idempotencyKey) {
        if (tenantId == null || userId == null || type == null || !type.matches("[a-z0-9._-]{1,80}")) {
            throw new IllegalArgumentException("Invalid realtime event identity");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 200) {
            throw new IllegalArgumentException("Invalid realtime idempotency key");
        }
    }

    private void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
