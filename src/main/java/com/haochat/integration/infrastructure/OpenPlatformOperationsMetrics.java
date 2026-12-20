package com.haochat.integration.infrastructure;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Open Platform-owned operational gauges; labels and values contain no tenant or payload data. */
@Component
public final class OpenPlatformOperationsMetrics {
    public OpenPlatformOperationsMetrics(JdbcTemplate jdbc, MeterRegistry registry) {
        register(registry, jdbc, "haochat.webhook.retry.pending",
                "Webhook deliveries waiting after a failed attempt",
                "SELECT COUNT(*) FROM open_platform_webhook_deliveries WHERE status='PENDING' AND attempt_count>0");
        register(registry, jdbc, "haochat.webhook.dead_letter.total",
                "Webhook deliveries currently in dead letter",
                "SELECT COUNT(*) FROM open_platform_webhook_deliveries WHERE status='DEAD_LETTER'");
    }

    private static void register(MeterRegistry registry, JdbcTemplate jdbc, String name,
            String description, String sql) {
        Gauge.builder(name, jdbc, value -> count(value, sql)).description(description).register(registry);
    }

    private static double count(JdbcTemplate jdbc, String sql) {
        try {
            Long value = jdbc.queryForObject(sql, Long.class);
            return value == null ? 0 : value.doubleValue();
        } catch (RuntimeException unavailableDuringMigration) {
            return Double.NaN;
        }
    }
}
