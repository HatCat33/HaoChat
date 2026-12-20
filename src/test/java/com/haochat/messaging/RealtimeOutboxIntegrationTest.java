package com.haochat.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import com.haochat.messaging.api.RealtimePublisher;
import com.haochat.messaging.infrastructure.RealtimeOutboxStore;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class RealtimeOutboxIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired private IdentityService identities;
    @Autowired private RealtimePublisher publisher;
    @Autowired private RealtimeOutboxStore store;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;

    private AuthPrincipal actor;

    @BeforeEach
    void setUp() {
        jdbc.execute("DELETE FROM realtime_outbox_events");
        String code = "outbox-" + UUID.randomUUID();
        IdentityService.BootstrapResult bootstrap = identities.bootstrap(code, code, "admin", "管理员",
                "strong-password-1", "bootstrap");
        actor = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin", "管理员", "TENANT_ADMIN");
    }

    @Test
    void transactionRollbackLeavesNoEventAndIdempotencyCreatesOneEvent() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            publisher.publish(actor.tenantId(), actor.userId(), "message.created", Map.of("id", "rollback"),
                    "rollback-key");
            throw new IllegalStateException("force rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(count("rollback-key")).isZero();

        transaction.executeWithoutResult(status -> {
            publisher.publish(actor.tenantId(), actor.userId(), "message.created", Map.of("id", "same"),
                    "same-key");
            publisher.publish(actor.tenantId(), actor.userId(), "message.created", Map.of("id", "same"),
                    "same-key");
        });
        assertThat(count("same-key")).isEqualTo(1);
    }

    @Test
    void claimsAreExclusiveExpiredLocksAreRecoverableAndPublishedEventsStayFinal() {
        publish("claim-a");
        publish("claim-b");

        List<RealtimeOutboxStore.ClaimedEvent> first = store.claim("instance-a", 1, Duration.ofSeconds(30));
        List<RealtimeOutboxStore.ClaimedEvent> second = store.claim("instance-b", 10, Duration.ofSeconds(30));
        assertThat(first).hasSize(1);
        assertThat(second).hasSize(1);
        assertThat(second.getFirst().id()).isNotEqualTo(first.getFirst().id());

        jdbc.update("UPDATE realtime_outbox_events SET locked_until = CURRENT_TIMESTAMP - INTERVAL '1 second' "
                + "WHERE id = ?", first.getFirst().id());
        List<RealtimeOutboxStore.ClaimedEvent> recovered = store.claim("instance-c", 10, Duration.ofSeconds(30));
        assertThat(recovered).extracting(RealtimeOutboxStore.ClaimedEvent::id).contains(first.getFirst().id());
        assertThat(store.markPublished(first.getFirst().id(), "instance-c")).isTrue();
        assertThat(store.claim("instance-d", 10, Duration.ofSeconds(30)))
                .extracting(RealtimeOutboxStore.ClaimedEvent::id).doesNotContain(first.getFirst().id());
    }

    @Test
    void failedEventIsRescheduledWithoutPayloadInFailureCode() {
        publish("retry-key");
        RealtimeOutboxStore.ClaimedEvent event = store.claim("instance-a", 1, Duration.ofSeconds(30)).getFirst();
        Instant next = Instant.now().plusSeconds(5);
        assertThat(store.reschedule(event.id(), "instance-a", "REDIS_TIMEOUT", next)).isTrue();

        Map<String, Object> state = jdbc.queryForMap("SELECT status, attempt_count, last_failure_code, locked_by "
                + "FROM realtime_outbox_events WHERE id = ?", event.id());
        assertThat(state.get("status")).isEqualTo("PENDING");
        assertThat(state.get("attempt_count")).isEqualTo(1);
        assertThat(state.get("last_failure_code")).isEqualTo("REDIS_TIMEOUT");
        assertThat(state.get("locked_by")).isNull();
    }

    @Test
    void expiredOwnerCannotChangeResultEvenBeforeOrAfterSameNodeReclaims() {
        publish("expired-owner");
        String old = "same-node/" + UUID.randomUUID();
        String fresh = "same-node/" + UUID.randomUUID();
        var id = store.claim(old, 1, Duration.ofSeconds(30)).getFirst().id();
        jdbc.update("UPDATE realtime_outbox_events SET locked_until = CURRENT_TIMESTAMP - INTERVAL '1 second' "
                + "WHERE id = ?", id);
        assertThat(store.markPublished(id, old)).isFalse();
        assertThat(store.reschedule(id, old, "REDIS_TIMEOUT", Instant.now())).isFalse();
        assertThat(store.claim(fresh, 10, Duration.ofSeconds(30)))
                .extracting(RealtimeOutboxStore.ClaimedEvent::id).contains(id);
        assertThat(store.reschedule(id, old, "REDIS_TIMEOUT", Instant.now())).isFalse();
        assertThat(store.markPublished(id, old)).isFalse();
        assertThat(store.markPublished(id, fresh)).isTrue();
        assertThat(jdbc.queryForObject("SELECT attempt_count FROM realtime_outbox_events WHERE id = ?",
                Integer.class, id)).isZero();
    }

    private void publish(String key) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> publisher.publish(actor.tenantId(),
                actor.userId(), "message.created", Map.of("messageId", key), key));
    }

    private int count(String key) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM realtime_outbox_events WHERE idempotency_key = ?",
                Integer.class, key);
    }
}
