package com.haochat.system.operations.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class DoctorMigrationTest {
    @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    private String status(boolean allow) {
        return status(allow, "public");
    }

    private String status(boolean allow, String schema) {
        String url = postgres.getJdbcUrl();
        var env = Map.of("HAOCHAT_DB_URL", url + (url.contains("?") ? "&" : "?") + "currentSchema=" + schema, "HAOCHAT_DB_USERNAME", postgres.getUsername(),
                "HAOCHAT_DB_PASSWORD", postgres.getPassword(), "HAOCHAT_DOCTOR_ALLOW_PENDING_MIGRATIONS",
                Boolean.toString(allow));
        return ConfigurationDoctor.inspect(env).checks().stream().filter(c -> c.id().equals("postgresql"))
                .findFirst().orElseThrow().code();
    }

    private Flyway migrations() {
        return Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()).load();
    }

    @Test void rejectsInvalidHistoryEvenWithMaintenancePermission() throws Exception {
        try (var connection = postgres.createConnection(""); var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA fixture_empty");
            assertThat(status(false, "fixture_empty")).isEqualTo("DATABASE_MIGRATION_REQUIRED");
            assertThat(status(true, "fixture_empty")).isEqualTo("DATABASE_MIGRATION_PENDING_ALLOWED");
            statement.execute("CREATE TABLE fixture_empty.some_data (id int)");
            assertThat(status(true, "fixture_empty")).isEqualTo("DATABASE_MIGRATION_HISTORY_INVALID");
            int index = 0;
            for (String rows : java.util.List.of("('1', true), ('3', true)", "('1', true), ('1', true)",
                    "('1', false)", "('1', true), ('2', false)", "('01', true)")) {
                String schema = "fixture_" + index++;
                statement.execute("CREATE SCHEMA " + schema);
                statement.execute("CREATE VIEW " + schema + ".flyway_schema_history(version,success) AS VALUES " + rows);
                assertThat(status(true, schema)).isEqualTo("DATABASE_MIGRATION_HISTORY_INVALID");
            }
            statement.execute("CREATE SCHEMA future_app");
            statement.execute("CREATE VIEW future_app.flyway_schema_history(version,success) AS VALUES ('45', true)");
            assertThat(status(true, "future_app")).isEqualTo("DATABASE_SCHEMA_NEWER_THAN_APPLICATION");
            statement.execute("CREATE SCHEMA broken_app");
            statement.execute("CREATE VIEW broken_app.flyway_schema_history AS SELECT 1 AS missing");
            assertThat(status(true, "broken_app")).isEqualTo("DATABASE_MIGRATION_HISTORY_UNREADABLE");
        }
    }

    @Test void acceptsActualApplicationSchema() {
        Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .target("43").load().migrate();
        assertThat(status(false)).isEqualTo("DATABASE_MIGRATION_REQUIRED");
        assertThat(status(true)).isEqualTo("DATABASE_MIGRATION_PENDING_ALLOWED");
        migrations().migrate();
        assertThat(migrations().info().current().getVersion().toString()).isEqualTo("44");
        assertThat(status(false)).isEqualTo("DATABASE_REACHABLE_SCHEMA_CURRENT");
    }
}
