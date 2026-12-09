package com.haochat.messaging.infrastructure;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class RealtimeOutboxMetrics {

    public RealtimeOutboxMetrics(JdbcTemplate jdbc, MeterRegistry registry) {
        Gauge.builder("haochat.realtime.outbox.pending", jdbc,
                        value -> count(value, "status = 'PENDING'"))
                .description("Realtime outbox events waiting for relay")
                .register(registry);
        Gauge.builder("haochat.realtime.outbox.retrying", jdbc,
                        value -> count(value, "status = 'PENDING' AND attempt_count > 0"))
                .description("Realtime outbox events waiting after a failed relay attempt")
                .register(registry);
        Gauge.builder("haochat.realtime.outbox.expired_locks", jdbc,
                        value -> count(value, "status = 'PROCESSING' AND locked_until < CURRENT_TIMESTAMP"))
                .description("Realtime outbox events whose relay lock can be recovered")
                .register(registry);
    }

    private static double count(JdbcTemplate jdbc, String condition) {
        Long value = jdbc.queryForObject("SELECT COUNT(*) FROM realtime_outbox_events WHERE " + condition,
                Long.class);
        return value == null ? 0 : value.doubleValue();
    }
}
