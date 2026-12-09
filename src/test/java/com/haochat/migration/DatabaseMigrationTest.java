package com.haochat.migration;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class DatabaseMigrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired
    private DataSource dataSource;

    @Test
    void flywayCreatesInitialSchema() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM platform_schema_version WHERE component = 'haochat-server'",
                Integer.class);

        assertThat(count).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_permissions", Integer.class)).isEqualTo(8);
        assertThat(jdbc.queryForList("SELECT code FROM organization_permissions WHERE code IN "
                + "('attendance.report.read', 'attendance.report.export') ORDER BY code", String.class))
                .containsExactly("attendance.report.export", "attendance.report.read");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name IN "
                + "('direct_conversations', 'direct_conversation_members', 'direct_messages', "
                + "'realtime_connection_tickets')", Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name IN "
                + "('group_chats', 'group_members', 'group_messages')", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name IN "
                + "('group_announcements', 'group_announcement_confirmations', 'group_message_mentions', "
                + "'conversation_preferences', 'in_app_notifications')", Integer.class)).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name IN "
                + "('stored_files', 'file_permissions', 'file_access_tickets')", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name IN ('file_versions', 'tenant_file_policies')",
                Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name IN "
                + "('account_devices', 'device_verification_challenges', 'account_handoffs')",
                Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema = 'public' AND table_name IN ('auth_sessions', 'realtime_connection_tickets') "
                + "AND column_name = 'device_id'", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema = 'public' AND table_name = 'audit_events' "
                + "AND column_name IN ('device_id', 'session_id')", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema = 'public' AND table_name = 'realtime_connection_tickets' "
                + "AND column_name = 'session_id'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name IN "
                + "('approval_definitions', 'approval_definition_versions', 'approval_drafts', "
                + "'approval_instances', 'approval_tasks', 'approval_watchers', 'approval_traces')",
                Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.table_constraints "
                + "WHERE table_schema = 'public' AND constraint_name IN "
                + "('approval_definitions_status_ck', 'approval_tasks_mode_ck', "
                + "'approval_tasks_status_ck', 'approval_tasks_decision_ck')", Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema = 'public' AND table_name = 'approval_traces' "
                + "AND column_name = 'sequence' AND is_nullable = 'NO'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name = 'approval_task_transfers'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name IN "
                + "('approval_task_countersigns', 'approval_attachments', 'attendance_shifts', "
                + "'attendance_groups', 'attendance_group_members', 'attendance_clock_records', "
                + "'attendance_calendar_days', 'attendance_group_schedules', "
                + "'attendance_result_corrections')", Integer.class)).isEqualTo(9);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema = 'public' AND table_name = 'attendance_result_corrections' "
                + "AND column_name IN ('previous_status_code', 'corrected_status_code', 'reason', "
                + "'created_by', 'device_id', 'session_id', 'request_id', 'correction_order')", Integer.class))
                .isEqualTo(8);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name IN "
                + "('attendance_leave_types','attendance_leave_balances','attendance_leave_requests',"
                + "'attendance_leave_balance_entries','attendance_correction_requests',"
                + "'attendance_request_policies','attendance_report_exports')", Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name IN "
                + "('governance_role_assignments','feature_flags','feature_flag_changes','risk_alerts',"
                + "'temporary_tenant_access','risk_alert_evidence')", Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForList("SELECT table_name FROM information_schema.views "
                + "WHERE table_schema = 'public' AND table_name IN "
                + "('identity_user_projection','identity_tenant_projection') ORDER BY table_name", String.class))
                .containsExactly("identity_tenant_projection", "identity_user_projection");
        assertThat(jdbc.queryForList("SELECT column_name FROM information_schema.columns "
                + "WHERE table_schema = 'public' AND table_name = 'identity_user_projection' "
                + "ORDER BY ordinal_position", String.class))
                .containsExactly("id", "tenant_id", "username", "display_name", "status", "role", "employee_no",
                        "phone", "email", "manager_user_id", "created_at", "updated_at");
        assertThat(jdbc.queryForList("SELECT column_name FROM information_schema.columns "
                + "WHERE table_schema = 'public' AND table_name = 'message_retention_runs' "
                + "AND column_name IN ('trigger_type','scheduled_for','failure_code') ORDER BY column_name",
                String.class)).containsExactly("failure_code", "scheduled_for", "trigger_type");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name = 'realtime_outbox_events'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT column_name FROM information_schema.columns "
                + "WHERE table_schema = 'public' AND table_name = 'realtime_outbox_events' "
                + "ORDER BY ordinal_position", String.class)).containsExactly(
                        "id", "tenant_id", "target_user_id", "event_type", "event_version", "payload_json",
                        "idempotency_key", "status", "attempt_count", "next_attempt_at", "locked_by",
                        "locked_until", "last_failure_code", "created_at", "published_at");
    }
}
