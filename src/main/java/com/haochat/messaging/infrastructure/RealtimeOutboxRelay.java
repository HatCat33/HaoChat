package com.haochat.messaging.infrastructure;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(prefix = "haochat.realtime", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RealtimeOutboxRelay {

    private static final Logger LOGGER = LoggerFactory.getLogger(RealtimeOutboxRelay.class);
    private static final Duration MAX_BACKOFF = Duration.ofMinutes(5);

    private final RealtimeOutboxStore store;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final String channel;
    private final String instanceId;
    private final int batchSize;
    private final Duration lockDuration;
    private final Counter publishedCounter;
    private final Counter failedCounter;

    public RealtimeOutboxRelay(RealtimeOutboxStore store, StringRedisTemplate redis, ObjectMapper objectMapper,
            @Value("${haochat.realtime.channel:haochat:realtime:v1}") String channel,
            @Value("${haochat.realtime.instance-id:${spring.application.name:haochat}-${random.uuid}}") String instanceId,
            @Value("${haochat.realtime.batch-size:100}") int batchSize,
            @Value("${haochat.realtime.lock-duration:PT30S}") Duration lockDuration,
            MeterRegistry meterRegistry) {
        this.store = store;
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.channel = channel;
        this.instanceId = instanceId;
        this.batchSize = Math.max(1, Math.min(batchSize, 500));
        this.lockDuration = lockDuration.compareTo(Duration.ofSeconds(5)) < 0 ? Duration.ofSeconds(5) : lockDuration;
        this.publishedCounter = meterRegistry.counter("haochat.realtime.outbox.published");
        this.failedCounter = meterRegistry.counter("haochat.realtime.outbox.failed");
    }

    @Scheduled(fixedDelayString = "${haochat.realtime.poll-delay:500}")
    public void relay() {
        for (RealtimeOutboxStore.ClaimedEvent event : store.claim(instanceId, batchSize, lockDuration)) {
            try {
                Long subscribers = redis.convertAndSend(channel, objectMapper.writeValueAsString(event.envelope()));
                if (subscribers == null || subscribers < 1) {
                    throw new IllegalStateException("No realtime subscribers available");
                }
                store.markPublished(event.id(), instanceId);
                publishedCounter.increment();
            } catch (RuntimeException exception) {
                String failureCode = safeFailureCode(exception);
                store.reschedule(event.id(), instanceId, failureCode,
                        Instant.now().plus(backoff(event.attemptCount() + 1)));
                failedCounter.increment();
                LOGGER.warn("Realtime outbox publish failed eventId={} failureCode={}", event.id(), failureCode);
            }
        }
    }

    static Duration backoff(int attempt) {
        long seconds = 1L << Math.min(Math.max(attempt - 1, 0), 8);
        return Duration.ofSeconds(Math.min(seconds, MAX_BACKOFF.toSeconds()));
    }

    private String safeFailureCode(RuntimeException exception) {
        String value = exception.getClass().getSimpleName().replaceAll("[^A-Za-z0-9]", "_")
                .toUpperCase(Locale.ROOT);
        return ("REDIS_" + value).substring(0, Math.min(80, 6 + value.length()));
    }
}
