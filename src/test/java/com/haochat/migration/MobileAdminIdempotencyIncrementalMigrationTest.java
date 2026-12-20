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
class MobileAdminIdempotencyIncrementalMigrationTest {
    @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Test
    void migratesV42ToV43AndEnforcesTenantScopedCommandKeys() throws Exception {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(postgres.getJdbcUrl());
        dataSource.setUser(postgres.getUsername());
        dataSource.setPassword(postgres.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("42").load().migrate();
        UUID tenant = UUID.randomUUID();
        UUID admin = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        try (var connection = dataSource.getConnection()) {
            connection.createStatement().execute("INSERT INTO tenants (id,tenant_code,name,status) VALUES ('"
                    + tenant + "','mobile-admin-inc','Mobile Admin Inc','ACTIVE')");
            try (var statement = connection.prepareStatement("INSERT INTO users "
                    + "(id,tenant_id,username,display_name,password_hash,status,role) VALUES "
                    + "(?,?,'admin','Admin','hash','ACTIVE','TENANT_ADMIN'),"
                    + "(?,?,'member','Member','hash','ACTIVE','MEMBER')")) {
                statement.setObject(1, admin);
                statement.setObject(2, tenant);
                statement.setObject(3, member);
                statement.setObject(4, tenant);
                statement.executeUpdate();
            }
        }

        var result = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("43")
                .load().migrate();
        assertThat(result.migrationsExecuted).isEqualTo(1);
        try (var connection = dataSource.getConnection()) {
            var tables = connection.createStatement().executeQuery("SELECT COUNT(*) FROM information_schema.tables "
                    + "WHERE table_schema='public' AND table_name IN "
                    + "('identity_lifecycle_commands','rtc_tenant_policy_commands','governance_alert_commands')");
            assertThat(tables.next()).isTrue();
            assertThat(tables.getInt(1)).isEqualTo(3);
            try (var statement = connection.prepareStatement("INSERT INTO identity_lifecycle_commands "
                    + "(tenant_id,actor_user_id,idempotency_key,target_user_id,request_hash,action) "
                    + "VALUES (?,?,?,?,repeat('a',64),'FREEZE')")) {
                statement.setObject(1, tenant);
                statement.setObject(2, admin);
                statement.setString(3, "mobile-command-1");
                statement.setObject(4, member);
                assertThat(statement.executeUpdate()).isEqualTo(1);
            }
        }
    }
}
