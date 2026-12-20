package com.haochat.system.operations;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Low-cardinality operational gauges. No tenant, user, message, file, or content labels are emitted. */
@Component
public final class OperationsMetrics {
    public OperationsMetrics(MeterRegistry registry, @Value("${haochat.operations.backup-marker-path}") String markerPath) {
        Path marker = Path.of(markerPath).toAbsolutePath().normalize();
        Gauge.builder("haochat.backup.age.seconds", marker, OperationsMetrics::backupAgeSeconds)
                .description("Seconds since the latest verified backup marker")
                .register(registry);
    }

    private static double backupAgeSeconds(Path marker) {
        try {
            long epoch = Long.parseLong(Files.readString(marker).trim());
            return Math.max(0, Instant.now().getEpochSecond() - epoch);
        } catch (Exception unavailable) {
            return Double.NaN;
        }
    }
}
