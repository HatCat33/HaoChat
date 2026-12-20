package com.haochat.migration;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class ExternalContactsIncrementalMigrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Test
    void migratesExistingV29DatabaseToV30WithCompatibleIdentityProjection() throws Exception {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(postgres.getJdbcUrl());
        dataSource.setUser(postgres.getUsername());
        dataSource.setPassword(postgres.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                .target("29").load().migrate();

        var result = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                .target("30").load().migrate();
        assertThat(result.migrationsExecuted).isEqualTo(1);
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            try (var rs = statement.executeQuery("SELECT * FROM identity_user_projection LIMIT 0")) {
                assertThat(rs.getMetaData().getColumnCount()).isEqualTo(14);
                assertThat(rs.getMetaData().getColumnName(13)).isEqualTo("member_type");
                assertThat(rs.getMetaData().getColumnName(14)).isEqualTo("external_organization");
            }
            try (var rs = statement.executeQuery("SELECT COUNT(*) FROM group_templates")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isZero();
            }
        }
    }
}
