package com.haochat.messaging.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class MessagingPersistence {
    private final JdbcTemplate jdbc;
    public MessagingPersistence(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    JdbcTemplate jdbc() { return jdbc; }
}
