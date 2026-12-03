package com.haochat.approval.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class ApprovalPersistence {
    private final JdbcTemplate jdbc;
    public ApprovalPersistence(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    JdbcTemplate jdbc() { return jdbc; }
}
