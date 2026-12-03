package com.haochat.attendance.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class AttendancePersistence {
    private final JdbcTemplate jdbc;
    public AttendancePersistence(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    JdbcTemplate jdbc() { return jdbc; }
}
