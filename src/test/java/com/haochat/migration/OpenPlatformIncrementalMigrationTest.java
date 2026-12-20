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
class OpenPlatformIncrementalMigrationTest {
    @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Test
    void migratesV41ToV42WithoutChangingExistingHumanIdentity() throws Exception {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(postgres.getJdbcUrl());
        dataSource.setUser(postgres.getUsername());
        dataSource.setPassword(postgres.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("41").load().migrate();
        UUID tenant = UUID.randomUUID();
        UUID admin = UUID.randomUUID();
        try (var connection = dataSource.getConnection()) {
            try (var statement = connection.prepareStatement(
                    "INSERT INTO tenants (id,tenant_code,name,status) VALUES (?, 'open-inc', 'Open Inc', 'ACTIVE')")) {
                statement.setObject(1, tenant); statement.executeUpdate();
            }
            try (var statement = connection.prepareStatement("INSERT INTO users "
                    + "(id,tenant_id,username,display_name,password_hash,status,role) "
                    + "VALUES (?,?,'admin','Admin','hash','ACTIVE','TENANT_ADMIN')")) {
                statement.setObject(1, admin); statement.setObject(2, tenant); statement.executeUpdate();
            }
        }
        var result = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("42")
                .load().migrate();
        assertThat(result.migrationsExecuted).isEqualTo(1);
        try (var connection = dataSource.getConnection()) {
            var identity = connection.createStatement().executeQuery(
                    "SELECT identity_type FROM users WHERE username='admin'");
            assertThat(identity.next()).isTrue();
            assertThat(identity.getString(1)).isEqualTo("HUMAN");
            var tables = connection.createStatement().executeQuery("SELECT COUNT(*) FROM information_schema.tables "
                    + "WHERE table_schema='public' AND table_name LIKE 'open_platform_%'");
            assertThat(tables.next()).isTrue();
            assertThat(tables.getInt(1)).isEqualTo(10);
            var projection = connection.createStatement().executeQuery(
                    "SELECT identity_type FROM identity_user_projection WHERE id='" + admin + "'");
            assertThat(projection.next()).isTrue();
            assertThat(projection.getString(1)).isEqualTo("HUMAN");
        }
    }
}
