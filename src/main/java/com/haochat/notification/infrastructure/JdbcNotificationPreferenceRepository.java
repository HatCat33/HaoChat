package com.haochat.notification.infrastructure;

import com.haochat.notification.NotificationPreferenceRepository;
import com.haochat.notification.NotificationPreferenceService.StoredPreference;
import java.sql.Time;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcNotificationPreferenceRepository implements NotificationPreferenceRepository {
    private final JdbcTemplate jdbc;

    public JdbcNotificationPreferenceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<StoredPreference> find(UUID tenantId, UUID userId) {
        return jdbc.query("""
                SELECT quiet_hours_enabled, quiet_start, quiet_end, preview_enabled, muted_categories
                FROM user_notification_preferences WHERE tenant_id = ? AND user_id = ?
                """, (rs, row) -> new StoredPreference(rs.getBoolean("quiet_hours_enabled"),
                        localTime(rs.getTime("quiet_start")), localTime(rs.getTime("quiet_end")),
                        rs.getBoolean("preview_enabled"),
                        List.of((String[]) rs.getArray("muted_categories").getArray())), tenantId, userId)
                .stream().findFirst();
    }

    @Override
    public void save(UUID tenantId, UUID userId, StoredPreference preference) {
        jdbc.update("""
                INSERT INTO user_notification_preferences
                    (tenant_id, user_id, quiet_hours_enabled, quiet_start, quiet_end, preview_enabled,
                     muted_categories, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?::varchar[], CURRENT_TIMESTAMP)
                ON CONFLICT (tenant_id, user_id) DO UPDATE SET
                    quiet_hours_enabled = EXCLUDED.quiet_hours_enabled, quiet_start = EXCLUDED.quiet_start,
                    quiet_end = EXCLUDED.quiet_end, preview_enabled = EXCLUDED.preview_enabled,
                    muted_categories = EXCLUDED.muted_categories, updated_at = CURRENT_TIMESTAMP
                """, tenantId, userId, preference.quietHoursEnabled(), time(preference.quietStart()),
                time(preference.quietEnd()), preference.previewEnabled(),
                preference.mutedCategories().toArray(String[]::new));
    }

    private LocalTime localTime(Time value) { return value == null ? null : value.toLocalTime(); }
    private Time time(LocalTime value) { return value == null ? null : Time.valueOf(value); }
}
