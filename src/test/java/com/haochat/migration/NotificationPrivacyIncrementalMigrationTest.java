package com.haochat.migration;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class NotificationPrivacyIncrementalMigrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Test
    void migratesExistingV30DatabaseToV31WithSafeDefaults() throws Exception {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(postgres.getJdbcUrl());
        dataSource.setUser(postgres.getUsername());
        dataSource.setPassword(postgres.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                .target("30").load().migrate();

        var result = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                .target("31").load().migrate();
        assertThat(result.migrationsExecuted).isEqualTo(1);
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            try (var rs = statement.executeQuery("SELECT sensitive_screen_capture_blocked, "
                    + "dynamic_watermark_enabled FROM tenant_message_policies")) {
                while (rs.next()) {
                    assertThat(rs.getBoolean(1)).isTrue();
                    assertThat(rs.getBoolean(2)).isTrue();
                }
            }
            try (var rs = statement.executeQuery("SELECT COUNT(*) FROM user_notification_preferences")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isZero();
            }
        }
    }
}
