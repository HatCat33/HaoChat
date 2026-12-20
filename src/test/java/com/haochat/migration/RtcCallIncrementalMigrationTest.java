package com.haochat.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class RtcCallIncrementalMigrationTest {
    @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Test
    void migratesV37ToV38WithDisabledTenantDefaultAndConstraints() throws Exception {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(postgres.getJdbcUrl());
        dataSource.setUser(postgres.getUsername());
        dataSource.setPassword(postgres.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("37").load().migrate();
        UUID tenant = UUID.randomUUID();
        UUID admin = UUID.randomUUID();
        try (var connection = dataSource.getConnection()) {
            connection.createStatement().execute("INSERT INTO tenants (id,tenant_code,name,status) VALUES ('"
                    + tenant + "','rtc-inc','RTC Inc','ACTIVE')");
            try (var statement = connection.prepareStatement("INSERT INTO users "
                    + "(id,tenant_id,username,display_name,password_hash,status,role) "
                    + "VALUES (?,?,'admin','Admin','hash','ACTIVE','TENANT_ADMIN')")) {
                statement.setObject(1, admin);
                statement.setObject(2, tenant);
                statement.executeUpdate();
            }
        }
        var result = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("38")
                .load().migrate();
        assertThat(result.migrationsExecuted).isEqualTo(1);
        try (var connection = dataSource.getConnection()) {
            try (var statement = connection.prepareStatement("SELECT enabled,media_enabled,max_concurrent_calls "
                    + "FROM rtc_tenant_policies WHERE tenant_id=?")) {
                statement.setObject(1, tenant);
                try (var rs = statement.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getBoolean("enabled")).isFalse();
                    assertThat(rs.getBoolean("media_enabled")).isFalse();
                    assertThat(rs.getInt("max_concurrent_calls")).isEqualTo(20);
                }
            }
            assertThat(connection.createStatement().executeQuery("SELECT COUNT(*) FROM rtc_calls").next()).isTrue();
            assertThat(connection.createStatement().executeQuery("SELECT COUNT(*) FROM rtc_call_events").next()).isTrue();
            assertThat(connection.createStatement().executeQuery("SELECT COUNT(*) FROM rtc_signaling_messages").next()).isTrue();
        }
    }
}
