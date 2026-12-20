package com.haochat.system.operations;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.stereotype.Component;

/** Mobile-safe operations projection. Values are global and low-cardinality; no business content is exposed. */
@Component
public final class OperationsMobileProjection {
    private final HealthEndpoint health;
    private final StorageHealthIndicator storage;
    private final MeterRegistry meters;
    private final IntegrationReadiness integrations;

    public OperationsMobileProjection(HealthEndpoint health, StorageHealthIndicator storage, MeterRegistry meters,
            IntegrationReadiness integrations) {
        this.health = health;
        this.storage = storage;
        this.meters = meters;
        this.integrations = integrations;
    }

    public Snapshot snapshot() {
        Double backupAge = metric("haochat.backup.age.seconds");
        return new Snapshot(health.health().getStatus().getCode(), storage.health().getStatus().getCode(),
                backupAge == null ? "MISSING" : backupAge <= 90_000 ? "FRESH" : "STALE",
                finiteLong(backupAge), finiteLong(metric("haochat.realtime.outbox.pending")),
                finiteLong(metric("haochat.realtime.outbox.retrying")),
                finiteLong(metric("haochat.webhook.retry.pending")),
                finiteLong(metric("haochat.webhook.dead_letter.total")),
                finiteLong(metric("haochat.rtc.control.failures")), readiness(), Instant.now());
    }

    public List<Capability> readiness() {
        return integrations.capabilities();
    }

    private Double metric(String name) {
        Gauge gauge = meters.find(name).gauge();
        if (gauge != null) return finite(gauge.value());
        Counter counter = meters.find(name).counter();
        return counter == null ? null : finite(counter.count());
    }

    private static Double finite(double value) {
        return Double.isFinite(value) ? value : null;
    }

    private static Long finiteLong(Double value) {
        return value == null ? null : Math.max(0L, Math.round(value));
    }

    public record Snapshot(String runtimeStatus, String storageStatus, String backupStatus, Long backupAgeSeconds,
            Long realtimeOutboxPending, Long realtimeOutboxRetrying, Long webhookRetryPending,
            Long webhookDeadLetters, Long rtcControlFailures, List<Capability> capabilities, Instant generatedAt) { }

    public record Capability(String name, String status, String code, String detail) { }
}
