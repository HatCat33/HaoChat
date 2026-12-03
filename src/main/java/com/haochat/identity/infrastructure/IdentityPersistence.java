package com.haochat.identity.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class IdentityPersistence {
    private final JdbcTemplate jdbc;
    public IdentityPersistence(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    JdbcTemplate jdbc() { return jdbc; }
}
