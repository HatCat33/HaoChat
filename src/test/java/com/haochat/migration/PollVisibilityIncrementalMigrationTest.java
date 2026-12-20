package com.haochat.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class PollVisibilityIncrementalMigrationTest {
    @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Test
    void oldVotesSurviveV43ToV44WithTheLegacyVisibilityDefault() {
        PGSimpleDataSource source = new PGSimpleDataSource();
        source.setURL(postgres.getJdbcUrl());
        source.setUser(postgres.getUsername());
        source.setPassword(postgres.getPassword());
        Flyway.configure().dataSource(source).locations("classpath:db/migration").target("43").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(source);
        UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), group = UUID.randomUUID();
        UUID poll = UUID.randomUUID(), option = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants(id,tenant_code,name,status) VALUES (?, 'poll-migration', 'Poll Migration', 'ACTIVE')", tenant);
        jdbc.update("INSERT INTO users(id,tenant_id,username,display_name,password_hash,status,role) "
                + "VALUES (?,?,'owner','Owner','synthetic','ACTIVE','TENANT_ADMIN')", user, tenant);
        jdbc.update("INSERT INTO group_chats(id,tenant_id,name,created_by) VALUES (?,?,'Migration group',?)", group, tenant, user);
        jdbc.update("INSERT INTO group_polls(id,tenant_id,group_id,created_by,title,poll_type,closes_at) "
                + "VALUES (?,?,?,?,'Existing poll','SINGLE',CURRENT_TIMESTAMP + INTERVAL '1 day')", poll, tenant, group, user);
        jdbc.update("INSERT INTO group_poll_options(id,tenant_id,poll_id,label,sort_order) VALUES (?,?,?,'Existing option',0)",
                option, tenant, poll);
        jdbc.update("INSERT INTO group_poll_votes(tenant_id,poll_id,option_id,user_id) VALUES (?,?,?,?)", tenant, poll, option, user);

        Flyway next = Flyway.configure().dataSource(source).locations("classpath:db/migration").target("44").load();
        assertThat(next.migrate().migrationsExecuted).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT result_visibility FROM group_polls WHERE id=?", String.class, poll)).isEqualTo("ALWAYS");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM group_poll_votes WHERE poll_id=? AND option_id=? AND user_id=?",
                Integer.class, poll, option, user)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT label FROM group_poll_options WHERE id=?", String.class, option)).isEqualTo("Existing option");
        assertThatThrownBy(() -> jdbc.update("UPDATE group_polls SET result_visibility='UNKNOWN' WHERE id=?", poll))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE group_polls SET result_visibility=NULL WHERE id=?", poll))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(next.migrate().migrationsExecuted).isZero();
    }
}
