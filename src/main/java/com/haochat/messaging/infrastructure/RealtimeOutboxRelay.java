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
    private final Counter leaseLostCounter;
    private final Counter writeFailedCounter;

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
        this.leaseLostCounter = meterRegistry.counter("haochat.realtime.outbox.lease.lost");
        this.writeFailedCounter = meterRegistry.counter("haochat.realtime.outbox.write.failed");
    }

    @Scheduled(fixedDelayString = "${haochat.realtime.poll-delay:500}")
    public void relay() {
        String owner = batchOwner(instanceId);
        long started = System.nanoTime();
        var batch = store.claim(owner, batchSize, lockDuration);
        for (RealtimeOutboxStore.ClaimedEvent event : batch) {
            if (Duration.ofNanos(System.nanoTime() - started).compareTo(lockDuration) >= 0) {
                leaseLostCounter.increment();
                continue;
            }
            String failureCode = null;
            try {
                Long subscribers = redis.convertAndSend(channel, objectMapper.writeValueAsString(event.envelope()));
                if (subscribers == null || subscribers < 1) {
                    throw new IllegalStateException("No realtime subscribers available");
                }
            } catch (RuntimeException exception) {
                failureCode = safeFailureCode(exception);
                failedCounter.increment();
                LOGGER.warn("Realtime outbox publish failed eventId={} failureCode={}", event.id(), failureCode);
            }
            recordOutcome(owner, event, failureCode);
        }
    }

    static String batchOwner(String instance) {
        // V29 locked_by is VARCHAR(120). Keep a recognizable prefix and a per-claim identifier.
        int end = instance.offsetByCodePoints(0, Math.min(instance.codePointCount(0, instance.length()), 83));
        return instance.substring(0, end) + "/" + UUID.randomUUID();
    }

    private void recordOutcome(String owner, RealtimeOutboxStore.ClaimedEvent event, String failureCode) {
        try {
            boolean recorded = failureCode == null
                    ? store.markPublished(event.id(), owner)
                    : store.reschedule(event.id(), owner, failureCode,
                            Instant.now().plus(backoff(event.attemptCount() + 1)));
            if (!recorded) leaseLostCounter.increment();
            else if (failureCode == null) publishedCounter.increment();
        } catch (RuntimeException failure) {
            // Leave the claim for timeout recovery. A Redis send may already have succeeded.
            writeFailedCounter.increment();
            LOGGER.warn("Realtime outbox outcome unavailable eventId={}", event.id());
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
