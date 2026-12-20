package com.haochat.rtc.infrastructure;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** RTC-owned aggregate failure gauge; it exposes no call, meeting, tenant, or participant identifier. */
@Component
public final class RtcOperationsMetrics {
    public RtcOperationsMetrics(JdbcTemplate jdbc, MeterRegistry registry) {
        Gauge.builder("haochat.rtc.control.failures", jdbc, RtcOperationsMetrics::count)
                .description("Failed RTC call and meeting media control sessions")
                .register(registry);
    }

    private static double count(JdbcTemplate jdbc) {
        try {
            Long value = jdbc.queryForObject("SELECT (SELECT COUNT(*) FROM rtc_calls WHERE state='FAILED') + "
                    + "(SELECT COUNT(*) FROM rtc_meeting_media_sessions WHERE state='FAILED')", Long.class);
            return value == null ? 0 : value.doubleValue();
        } catch (RuntimeException unavailableDuringMigration) {
            return Double.NaN;
        }
    }
}
