package com.haochat.group.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class GroupPersistence {
    private final JdbcTemplate jdbc;
    public GroupPersistence(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    JdbcTemplate jdbc() { return jdbc; }
}
