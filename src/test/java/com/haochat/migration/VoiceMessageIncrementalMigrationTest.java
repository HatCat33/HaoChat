package com.haochat.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class VoiceMessageIncrementalMigrationTest {
    @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Test
    void migratesV36ToV37WithoutChangingExistingMessages() throws Exception {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(postgres.getJdbcUrl()); dataSource.setUser(postgres.getUsername());
        dataSource.setPassword(postgres.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("36").load().migrate();
        UUID tenantId = UUID.randomUUID(); UUID adminId = UUID.randomUUID(); UUID memberId = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID(); UUID messageId = UUID.randomUUID();
        try (var connection = dataSource.getConnection()) {
            connection.createStatement().execute("INSERT INTO tenants (id, tenant_code, name, status) VALUES ('"
                    + tenantId + "','voice-inc','Voice Inc','ACTIVE')");
            try (var statement = connection.prepareStatement("""
                    INSERT INTO users (id, tenant_id, username, display_name, password_hash, status, role)
                    VALUES (?, ?, ?, ?, 'test-hash', 'ACTIVE', ?), (?, ?, ?, ?, 'test-hash', 'ACTIVE', 'MEMBER')
                    """)) {
                statement.setObject(1, adminId); statement.setObject(2, tenantId); statement.setString(3, "admin");
                statement.setString(4, "Admin"); statement.setString(5, "TENANT_ADMIN");
                statement.setObject(6, memberId); statement.setObject(7, tenantId); statement.setString(8, "member");
                statement.setString(9, "Member"); statement.executeUpdate();
            }
            try (var statement = connection.prepareStatement("""
                    INSERT INTO direct_conversations
                        (id, tenant_id, participant_low_id, participant_high_id, last_sequence)
                    VALUES (?, ?, ?, ?, 1)
                    """)) {
                statement.setObject(1, conversationId); statement.setObject(2, tenantId);
                UUID low = adminId.compareTo(memberId) < 0 ? adminId : memberId;
                UUID high = adminId.compareTo(memberId) < 0 ? memberId : adminId;
                statement.setObject(3, low); statement.setObject(4, high); statement.executeUpdate();
            }
            try (var statement = connection.prepareStatement("""
                    INSERT INTO direct_messages
                        (id, tenant_id, conversation_id, sender_user_id, client_message_id, sequence,
                         message_type, content)
                    VALUES (?, ?, ?, ?, ?, 1, 'TEXT', 'existing text')
                    """)) {
                statement.setObject(1, messageId); statement.setObject(2, tenantId);
                statement.setObject(3, conversationId); statement.setObject(4, adminId);
                statement.setObject(5, UUID.randomUUID()); statement.executeUpdate();
            }
        }
        var result = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("37")
                .load().migrate();
        assertThat(result.migrationsExecuted).isEqualTo(1);
        try (var connection = dataSource.getConnection()) {
            try (var statement = connection.prepareStatement(
                    "SELECT message_type, content, voice_duration_seconds FROM direct_messages WHERE id = ?")) {
                statement.setObject(1, messageId);
                try (var rs = statement.executeQuery()) {
                    assertThat(rs.next()).isTrue(); assertThat(rs.getString("message_type")).isEqualTo("TEXT");
                    assertThat(rs.getString("content")).isEqualTo("existing text");
                    assertThat(rs.getObject("voice_duration_seconds")).isNull();
                }
            }
            assertThat(connection.createStatement().executeQuery(
                    "SELECT COUNT(*) FROM voice_message_heard_receipts").next()).isTrue();
            try (var statement = connection.prepareStatement("""
                    INSERT INTO direct_messages
                        (id, tenant_id, conversation_id, sender_user_id, client_message_id, sequence,
                         message_type, file_id, voice_duration_seconds)
                    VALUES (?, ?, ?, ?, ?, 2, 'VOICE', ?, 0)
                    """)) {
                statement.setObject(1, UUID.randomUUID()); statement.setObject(2, tenantId);
                statement.setObject(3, conversationId); statement.setObject(4, adminId);
                statement.setObject(5, UUID.randomUUID()); statement.setObject(6, UUID.randomUUID());
                assertThatThrownBy(statement::executeUpdate).isInstanceOf(java.sql.SQLException.class);
            }
        }
    }
}
