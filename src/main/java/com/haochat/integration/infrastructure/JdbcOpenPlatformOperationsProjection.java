package com.haochat.integration.infrastructure;

import com.haochat.integration.api.OpenPlatformOperationsProjection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcOpenPlatformOperationsProjection implements OpenPlatformOperationsProjection {
    private final JdbcTemplate jdbc;

    public JdbcOpenPlatformOperationsProjection(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Status snapshot() {
        return new Status(count("SELECT COUNT(*) FROM open_platform_applications"),
                count("SELECT COUNT(*) FROM open_platform_applications WHERE status = 'ACTIVE'"),
                count("SELECT COUNT(*) FROM open_platform_webhook_subscriptions"),
                count("SELECT COUNT(*) FROM open_platform_webhook_subscriptions WHERE status = 'ACTIVE'"),
                count("SELECT COUNT(*) FROM open_platform_bot_identities"),
                count("SELECT COUNT(*) FROM open_platform_bot_installations WHERE status = 'ACTIVE'"),
                count("SELECT COUNT(*) FROM open_platform_webhook_deliveries WHERE status IN ('PENDING','DELIVERING')"),
                count("SELECT COUNT(*) FROM open_platform_webhook_deliveries WHERE status = 'DEAD_LETTER'"));
    }

    private long count(String sql) {
        Number value = jdbc.queryForObject(sql, Number.class);
        return value == null ? 0 : value.longValue();
    }
}
