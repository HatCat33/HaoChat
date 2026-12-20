package com.haochat.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class IdentityInvitationIncrementalMigrationTest {
    @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Test
    void migratesV35ToV36WhilePreservingExistingTenantUsersAndInvitation() throws Exception {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(postgres.getJdbcUrl()); dataSource.setUser(postgres.getUsername());
        dataSource.setPassword(postgres.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("35").load().migrate();
        UUID tenantId = UUID.randomUUID(); UUID adminId = UUID.randomUUID(); UUID invitationId = UUID.randomUUID();
        try (var connection = dataSource.getConnection()) {
            try (var statement = connection.prepareStatement(
                    "INSERT INTO tenants (id, tenant_code, name, status) VALUES (?, ?, ?, 'ACTIVE')")) {
                statement.setObject(1, tenantId); statement.setString(2, "migration-company");
                statement.setString(3, "Migration Company"); statement.executeUpdate();
            }
            try (var statement = connection.prepareStatement("""
                    INSERT INTO users (id, tenant_id, username, display_name, password_hash, status, role, phone, email)
                    VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'TENANT_ADMIN', ?, ?)
                    """)) {
                statement.setObject(1, adminId); statement.setObject(2, tenantId);
                statement.setString(3, "migration-admin"); statement.setString(4, "Migration Admin");
                statement.setString(5, "test-only-password-hash"); statement.setString(6, "+8613800000000");
                statement.setString(7, "migration-admin@example.test"); statement.executeUpdate();
            }
            try (var statement = connection.prepareStatement("""
                    INSERT INTO invitations (id, tenant_id, username, display_name, invite_token_hash, expires_at, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """)) {
                statement.setObject(1, invitationId); statement.setObject(2, tenantId);
                statement.setString(3, "invited-user"); statement.setString(4, "Invited User");
                statement.setString(5, "a".repeat(64));
                statement.setTimestamp(6, Timestamp.from(Instant.now().plusSeconds(3600)));
                statement.setObject(7, adminId); statement.executeUpdate();
            }
        }
        var result = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("36").load().migrate();
        assertThat(result.migrationsExecuted).isEqualTo(1);
        try (var connection = dataSource.getConnection()) {
            try (var statement = connection.prepareStatement("""
                    SELECT password_enabled, email_code_enabled, phone_code_enabled,
                        invitation_registration_enabled, open_registration_enabled
                    FROM tenant_login_policies WHERE tenant_id = ?
                    """)) {
                statement.setObject(1, tenantId);
                try (var rs = statement.executeQuery()) {
                    assertThat(rs.next()).isTrue(); assertThat(rs.getBoolean("password_enabled")).isTrue();
                    assertThat(rs.getBoolean("email_code_enabled")).isFalse();
                    assertThat(rs.getBoolean("phone_code_enabled")).isFalse();
                    assertThat(rs.getBoolean("invitation_registration_enabled")).isTrue();
                    assertThat(rs.getBoolean("open_registration_enabled")).isFalse();
                }
            }
            try (var statement = connection.prepareStatement("""
                    SELECT username, display_name, max_uses, used_count, revoked_at FROM invitations WHERE id = ?
                    """)) {
                statement.setObject(1, invitationId);
                try (var rs = statement.executeQuery()) {
                    assertThat(rs.next()).isTrue(); assertThat(rs.getString("username")).isEqualTo("invited-user");
                    assertThat(rs.getString("display_name")).isEqualTo("Invited User");
                    assertThat(rs.getInt("max_uses")).isEqualTo(1); assertThat(rs.getInt("used_count")).isZero();
                    assertThat(rs.getTimestamp("revoked_at")).isNull();
                }
            }
            try (var statement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM identity_verification_challenges WHERE tenant_id = ?")) {
                statement.setObject(1, tenantId);
                try (var rs = statement.executeQuery()) { assertThat(rs.next()).isTrue(); assertThat(rs.getInt(1)).isZero(); }
            }
        }
    }
}
