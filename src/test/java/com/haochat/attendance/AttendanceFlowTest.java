package com.haochat.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import com.haochat.approval.ApprovalService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class AttendanceFlowTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired private IdentityService identityService;
    @Autowired private AttendanceService attendanceService;
    @Autowired private AttendanceWorkflowService workflowService;
    @Autowired private ApprovalService approvalService;
    @Autowired private AttendanceReportService reportService;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void adminCreatesFixedShiftAndEffectiveGroup() {
        Users users = users("attendance-fixed-" + UUID.randomUUID());
        AttendanceService.Shift shift = attendanceService.createShift(users.owner(), "标准班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "create-shift");
        LocalDate effective = LocalDate.now().plusDays(1);
        AttendanceService.Group group = attendanceService.createFixedGroup(users.owner(), "研发固定班", shift.id(),
                effective, List.of(users.member().userId()), "create-group");

        assertThat(group.groupType()).isEqualTo("FIXED");
        assertThat(group.effectiveFrom()).isEqualTo(effective);
        assertThat(group.members()).singleElement().satisfies(member -> {
            assertThat(member.userId()).isEqualTo(users.member().userId());
            assertThat(member.effectiveFrom()).isEqualTo(effective);
        });
        assertThat(attendanceService.groups(users.member())).extracting(AttendanceService.Group::id)
                .containsExactly(group.id());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE tenant_id = ? "
                + "AND event_type IN ('ATTENDANCE_SHIFT_CREATED','ATTENDANCE_GROUP_CREATED')",
                Integer.class, users.owner().tenantId())).isEqualTo(2);
    }

    @Test
    void permissionsTenantBoundariesAndOverlapsFailClosed() {
        Users users = users("attendance-boundary-" + UUID.randomUUID());
        Users foreign = users("attendance-foreign-" + UUID.randomUUID());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.createShift(users.member(), "越权班", LocalTime.of(9, 0),
                        LocalTime.of(18, 0), 60, "member-create")).getStatusCode().value()).isEqualTo(403);
        AttendanceService.Shift shift = attendanceService.createShift(users.owner(), "标准班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "shift");
        LocalDate effective = LocalDate.now().plusDays(2);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.createFixedGroup(users.owner(), "跨租户", shift.id(), effective,
                        List.of(foreign.member().userId()), "foreign-user")).getStatusCode().value()).isEqualTo(400);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.createFixedGroup(users.owner(), "跨租户班次", foreignShift(foreign).id(),
                        effective, List.of(users.member().userId()), "foreign-shift")).getStatusCode().value())
                .isEqualTo(404);
        attendanceService.createFixedGroup(users.owner(), "第一组", shift.id(), effective,
                List.of(users.member().userId()), "first");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.createFixedGroup(users.owner(), "重叠组", shift.id(), effective.plusDays(1),
                        List.of(users.member().userId()), "overlap")).getStatusCode().value()).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM attendance_groups WHERE tenant_id = ?",
                Integer.class, users.owner().tenantId())).isEqualTo(1);
    }

    @Test
    void memberClocksByWifiAndFieldWithImmutableRawContext() {
        Users users = users("attendance-clock-" + UUID.randomUUID());
        AttendanceService.Shift shift = attendanceService.createShift(users.owner(), "标准班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "shift");
        attendanceService.createFixedGroup(users.owner(), "当日组", shift.id(), LocalDate.now().minusDays(1),
                List.of(users.member().userId()), "group");
        attendanceService.createCalendarDay(users.owner(), LocalDate.now(), "WORKDAY", "测试工作日",
                "calendar-workday");

        assertThat(attendanceService.today(users.member()).assignment()).isNotNull();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.clock(users.member(), "IN", "WIFI", "office-5g",
                        new BigDecimal("31.230400"), new BigDecimal("121.473700"), null, "非法混合输入", false,
                        "mixed-wifi")).getStatusCode().value()).isEqualTo(400);
        AttendanceService.Today clockedIn = attendanceService.clock(users.member(), "IN", "WIFI", "office-5g",
                null, null, null, "上班", false, "clock-in");
        assertThat(clockedIn.records()).singleElement().satisfies(record -> {
            assertThat(record.clockType()).isEqualTo("IN");
            assertThat(record.method()).isEqualTo("WIFI");
            assertThat(record.wifiIdentifier()).isEqualTo("office-5g");
            assertThat(record.userId()).isEqualTo(users.member().userId());
            assertThat(record.username()).isEqualTo("member");
            assertThat(record.displayName()).isEqualTo("成员");
        });
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.clock(users.member(), "IN", "WIFI", "office-5g", null, null,
                        null, "重复", false, "repeat")).getStatusCode().value()).isEqualTo(409);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.clock(users.member(), "OUT", "FIELD", null,
                        new BigDecimal("31.230400"), new BigDecimal("121.473700"), "客户现场", "", false,
                        "no-privacy")).getStatusCode().value()).isEqualTo(400);
        AttendanceService.Today clockedOut = attendanceService.clock(users.member(), "OUT", "FIELD", null,
                new BigDecimal("31.230400"), new BigDecimal("121.473700"), "客户现场", "拜访客户", true,
                "clock-out");
        assertThat(clockedOut.records()).hasSize(2);
        assertThat(attendanceService.clockRecords(users.owner(), LocalDate.now())).hasSize(2)
                .allSatisfy(record -> assertThat(record.userId()).isEqualTo(users.member().userId()));
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.clockRecords(users.member(), LocalDate.now())).getStatusCode().value())
                .isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM attendance_clock_records WHERE tenant_id = ? "
                + "AND device_id = ? AND session_id = ? AND request_id IS NOT NULL",
                Integer.class, users.owner().tenantId(), users.member().deviceId(), users.member().sessionId()))
                .isEqualTo(2);
    }

    @Test
    void memberWithoutEffectiveGroupCannotClock() {
        Users users = users("attendance-no-group-" + UUID.randomUUID());
        assertThat(attendanceService.today(users.member()).assignment()).isNull();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.clock(users.member(), "IN", "WIFI", "office", null, null,
                        null, "", false, "no-group")).getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void adminCreatesImmutableCalendarAndNonWorkingDayRejectsClock() {
        Users users = users("attendance-calendar-" + UUID.randomUUID());
        AttendanceService.Shift shift = attendanceService.createShift(users.owner(), "日历班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "shift");
        attendanceService.createFixedGroup(users.owner(), "日历组", shift.id(), LocalDate.now().minusDays(1),
                List.of(users.member().userId()), "group");
        LocalDate today = LocalDate.now();
        AttendanceService.CalendarDay holiday = attendanceService.createCalendarDay(users.owner(), today,
                "PUBLIC_HOLIDAY", "法定节假日", "calendar-create");

        assertThat(holiday.nonWorking()).isTrue();
        assertThat(attendanceService.today(users.member()).calendarDay().name()).isEqualTo("法定节假日");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.clock(users.member(), "IN", "WIFI", "office", null, null,
                        null, "", false, "holiday-clock")).getStatusCode().value()).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM attendance_clock_records WHERE tenant_id = ?",
                Integer.class, users.owner().tenantId())).isZero();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.createCalendarDay(users.owner(), today, "WORKDAY", "覆盖",
                        "calendar-overwrite")).getStatusCode().value()).isEqualTo(409);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.createCalendarDay(users.member(), today.plusDays(1), "REST_DAY", "越权",
                        "member-calendar")).getStatusCode().value()).isEqualTo(403);
        assertThat(attendanceService.calendarDays(users.owner(), today, today)).singleElement()
                .extracting(AttendanceService.CalendarDay::dayType).isEqualTo("PUBLIC_HOLIDAY");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.calendarDays(users.member(), today, today)).getStatusCode().value())
                .isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE tenant_id = ? "
                + "AND event_type = 'ATTENDANCE_CALENDAR_DAY_CREATED' AND device_id IS NULL "
                + "AND session_id IS NULL AND request_id = 'calendar-create'", Integer.class,
                users.owner().tenantId())).isEqualTo(1);
    }

    @Test
    void explicitWeekendWorkdayOverridesDefaultCalendar() {
        Users users = users("attendance-weekend-" + UUID.randomUUID());
        Users foreign = users("attendance-weekend-foreign-" + UUID.randomUUID());
        LocalDate saturday = LocalDate.now();
        while (saturday.getDayOfWeek() != java.time.DayOfWeek.SATURDAY) saturday = saturday.plusDays(1);
        AttendanceService.CalendarDay workday = attendanceService.createCalendarDay(users.owner(), saturday,
                "WORKDAY", "周末调休工作日", "weekend-workday");
        attendanceService.createCalendarDay(foreign.owner(), saturday, "REST_DAY", "外部企业休息日",
                "foreign-calendar");

        assertThat(workday.dayType()).isEqualTo("WORKDAY");
        assertThat(workday.nonWorking()).isFalse();
        assertThat(workday.source()).isEqualTo("EXPLICIT");
        assertThat(attendanceService.calendarDays(users.owner(), saturday, saturday)).singleElement()
                .extracting(AttendanceService.CalendarDay::name).isEqualTo("周末调休工作日");
        assertThat(attendanceService.calendarDays(users.owner(), saturday, saturday))
                .noneSatisfy(day -> assertThat(day.name()).isEqualTo("外部企业休息日"));
    }

    @Test
    void scheduledGroupRequiresImmutableDailyShift() {
        Users users = users("attendance-scheduled-" + UUID.randomUUID());
        Users foreign = users("att-sch-foreign-" + UUID.randomUUID());
        AttendanceService.Shift morning = attendanceService.createShift(users.owner(), "早班", "FIXED",
                LocalTime.of(8, 0), LocalTime.of(17, 0), null, null, 60, "morning");
        LocalDate today = LocalDate.now();
        AttendanceService.Group group = attendanceService.createGroup(users.owner(), "客服排班", "SCHEDULED",
                null, today.minusDays(1), List.of(users.member().userId()), "scheduled-group");

        assertThat(attendanceService.today(users.member()).assignment()).isNull();
        assertThat(attendanceService.today(users.member()).assignmentReason()).isEqualTo("今天尚未安排班次");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.clock(users.member(), "IN", "WIFI", "office", null, null,
                        null, "", false, "no-schedule")).getStatusCode().value()).isEqualTo(409);

        AttendanceService.ScheduleDay day = attendanceService.createScheduleDay(users.owner(), group.id(), today,
                morning.id(), "schedule-day");
        assertThat(day.shiftName()).isEqualTo("早班");
        assertThat(attendanceService.today(users.member()).assignment()).satisfies(assignment -> {
            assertThat(assignment.groupType()).isEqualTo("SCHEDULED");
            assertThat(assignment.shiftName()).isEqualTo("早班");
        });
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.createScheduleDay(users.owner(), group.id(), today, morning.id(),
                        "overwrite")).getStatusCode().value()).isEqualTo(409);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.createScheduleDay(users.member(), group.id(), today.plusDays(1),
                        morning.id(), "member-schedule")).getStatusCode().value()).isEqualTo(403);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.createScheduleDay(users.owner(), group.id(), today.plusDays(1),
                        foreignShift(foreign).id(), "foreign-shift")).getStatusCode().value()).isEqualTo(404);
        assertThat(attendanceService.scheduleDays(users.owner(), group.id(), today, today)).singleElement()
                .extracting(AttendanceService.ScheduleDay::shiftId).isEqualTo(morning.id());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE tenant_id = ? "
                + "AND event_type = 'ATTENDANCE_SCHEDULE_CREATED' AND request_id = 'schedule-day'",
                Integer.class, users.owner().tenantId())).isEqualTo(1);
    }

    @Test
    void flexibleShiftResolvesForMemberAndRejectsInvalidCombinations() {
        Users users = users("attendance-flexible-" + UUID.randomUUID());
        AttendanceService.Shift flexible = attendanceService.createShift(users.owner(), "研发弹性班", "FLEXIBLE",
                LocalTime.of(8, 0), null, LocalTime.of(10, 0), 480, 60, "flexible-shift");
        AttendanceService.Group group = attendanceService.createGroup(users.owner(), "研发弹性组", "FLEXIBLE",
                flexible.id(), LocalDate.now().minusDays(1), List.of(users.member().userId()), "flexible-group");

        assertThat(group.groupType()).isEqualTo("FLEXIBLE");
        assertThat(group.latestStartTime()).isEqualTo(LocalTime.of(10, 0));
        assertThat(group.requiredMinutes()).isEqualTo(480);
        assertThat(attendanceService.today(users.member()).assignment()).satisfies(assignment -> {
            assertThat(assignment.shiftType()).isEqualTo("FLEXIBLE");
            assertThat(assignment.latestStartTime()).isEqualTo(LocalTime.of(10, 0));
            assertThat(assignment.requiredMinutes()).isEqualTo(480);
        });
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.createShift(users.owner(), "坏弹性班", "FLEXIBLE",
                        LocalTime.of(10, 0), null, LocalTime.of(9, 0), 480, 0, "bad-flex"))
                .getStatusCode().value()).isEqualTo(400);
        AttendanceService.Shift fixed = attendanceService.createShift(users.owner(), "普通班", "FIXED",
                LocalTime.of(9, 0), LocalTime.of(18, 0), null, null, 60, "fixed");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.createGroup(users.owner(), "类型错配", "FLEXIBLE", fixed.id(),
                        LocalDate.now().plusDays(1), List.of(users.owner().userId()), "mismatch"))
                .getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void dailyResultsIdentifyFixedShiftAnomaliesWithoutMutatingRawRecords() {
        Users users = users("attendance-result-" + UUID.randomUUID());
        AttendanceService.Shift shift = attendanceService.createShift(users.owner(), "结果班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "result-shift");
        LocalDate today = LocalDate.now();
        attendanceService.createFixedGroup(users.owner(), "结果组", shift.id(), today.minusDays(1),
                List.of(users.member().userId()), "result-group");
        attendanceService.createCalendarDay(users.owner(), today, "WORKDAY", "结果工作日", "result-calendar");
        UUID groupId = attendanceService.today(users.member()).assignment().groupId();
        java.time.Instant late = today.atTime(9, 15).atZone(ZoneId.of("Asia/Shanghai")).toInstant();
        java.time.Instant early = today.atTime(17, 30).atZone(ZoneId.of("Asia/Shanghai")).toInstant();
        insertClock(users, groupId, shift.id(), today, "IN", late);
        insertClock(users, groupId, shift.id(), today, "OUT", early);
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM attendance_clock_records WHERE tenant_id = ?",
                Integer.class, users.owner().tenantId());

        assertThat(attendanceService.dailyResults(users.member(), today, today, null)).singleElement()
                .satisfies(result -> {
                    assertThat(result.statusCode()).isEqualTo("LATE_EARLY");
                    assertThat(result.statusDescription()).isEqualTo("迟到、早退");
                    assertThat(result.clocks()).hasSize(2);
                });
        assertThat(attendanceService.dailyResults(users.owner(), today, today, users.member().userId()))
                .singleElement().extracting(AttendanceService.DailyResult::statusCode).isEqualTo("LATE_EARLY");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.dailyResults(users.member(), today, today, users.owner().userId()))
                .getStatusCode().value()).isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM attendance_clock_records WHERE tenant_id = ?",
                Integer.class, users.owner().tenantId())).isEqualTo(before);
    }

    @Test
    void dailyResultsCoverMissingNonWorkingUnassignedAndFlexibleMinutes() {
        LocalDate workday = LocalDate.now();
        Users missing = users("attendance-result-missing-" + UUID.randomUUID());
        AttendanceService.Shift fixed = attendanceService.createShift(missing.owner(), "缺卡班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "missing-shift");
        attendanceService.createFixedGroup(missing.owner(), "缺卡组", fixed.id(), workday.minusDays(1),
                List.of(missing.member().userId()), "missing-group");
        attendanceService.createCalendarDay(missing.owner(), workday, "WORKDAY", "缺卡工作日",
                "missing-workday");
        assertThat(attendanceService.dailyResults(missing.member(), workday, workday, null)).singleElement()
                .satisfies(result -> {
                    assertThat(result.statusCode()).isEqualTo("MISSING_BOTH");
                    assertThat(result.clocks()).isEmpty();
                });

        Users calendar = users("attendance-result-calendar-" + UUID.randomUUID());
        LocalDate holiday = workday.plusDays(1);
        attendanceService.createCalendarDay(calendar.owner(), holiday, "PUBLIC_HOLIDAY", "结果法定节假日",
                "result-holiday");
        assertThat(attendanceService.dailyResults(calendar.member(), holiday, holiday, null)).singleElement()
                .extracting(AttendanceService.DailyResult::statusCode).isEqualTo("NON_WORKING");
        LocalDate plainWorkday = holiday.plusDays(1);
        while (plainWorkday.getDayOfWeek() == java.time.DayOfWeek.SATURDAY
                || plainWorkday.getDayOfWeek() == java.time.DayOfWeek.SUNDAY) plainWorkday = plainWorkday.plusDays(1);
        assertThat(attendanceService.dailyResults(calendar.member(), plainWorkday, plainWorkday, null)).singleElement()
                .extracting(AttendanceService.DailyResult::statusCode).isEqualTo("UNASSIGNED");

        Users flexible = users("attendance-result-flexible-" + UUID.randomUUID());
        AttendanceService.Shift flexShift = attendanceService.createShift(flexible.owner(), "结果弹性班", "FLEXIBLE",
                LocalTime.of(8, 0), null, LocalTime.of(10, 0), 480, 60, "result-flex-shift");
        attendanceService.createGroup(flexible.owner(), "结果弹性组", "FLEXIBLE", flexShift.id(),
                workday.minusDays(1), List.of(flexible.member().userId()), "result-flex-group");
        attendanceService.createCalendarDay(flexible.owner(), workday, "WORKDAY", "弹性工作日",
                "flex-workday");
        UUID flexGroupId = attendanceService.today(flexible.member()).assignment().groupId();
        insertClock(flexible, flexGroupId, flexShift.id(), workday, "IN",
                workday.atTime(9, 0).atZone(ZoneId.of("Asia/Shanghai")).toInstant());
        insertClock(flexible, flexGroupId, flexShift.id(), workday, "OUT",
                workday.atTime(16, 0).atZone(ZoneId.of("Asia/Shanghai")).toInstant());
        assertThat(attendanceService.dailyResults(flexible.member(), workday, workday, null)).singleElement()
                .extracting(AttendanceService.DailyResult::statusCode).isEqualTo("INSUFFICIENT_MINUTES");
    }

    @Test
    void dailyResultRangeAndTenantBoundariesFailClosed() {
        Users users = users("attendance-result-range-" + UUID.randomUUID());
        Users foreign = users("attendance-result-foreign-" + UUID.randomUUID());
        LocalDate from = LocalDate.of(2026, 10, 1);

        assertThat(attendanceService.dailyResults(users.owner(), from, from.plusDays(30), users.member().userId()))
                .hasSize(31);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.dailyResults(users.owner(), from, from.plusDays(31),
                        users.member().userId())).getStatusCode().value()).isEqualTo(400);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.dailyResults(users.owner(), from, from, foreign.member().userId()))
                .getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void adminCorrectionsAreAppendOnlyAuditedAndVisibleToMember() {
        Users users = users("att-corr-" + UUID.randomUUID());
        Users foreign = users("att-corr-x-" + UUID.randomUUID());
        LocalDate today = LocalDate.now();
        AttendanceService.Shift shift = attendanceService.createShift(users.owner(), "纠正班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "correction-shift");
        attendanceService.createFixedGroup(users.owner(), "纠正组", shift.id(), today.minusDays(1),
                List.of(users.member().userId()), "correction-group");
        attendanceService.createCalendarDay(users.owner(), today, "WORKDAY", "纠正工作日",
                "correction-calendar");

        assertThat(attendanceService.correctResult(users.owner(), users.member().userId(), today, "NORMAL",
                "员工提交纸质签到证明", "correction-one")).satisfies(result -> {
                    assertThat(result.statusCode()).isEqualTo("NORMAL");
                    assertThat(result.statusDescription()).contains("人工纠正");
                    assertThat(result.corrections()).singleElement().satisfies(correction -> {
                        assertThat(correction.previousStatusCode()).isEqualTo("MISSING_BOTH");
                        assertThat(correction.reason()).isEqualTo("员工提交纸质签到证明");
                    });
                });
        attendanceService.correctResult(users.owner(), users.member().userId(), today, "MISSING_OUT",
                "复核后仅确认上班签到", "correction-two");
        assertThat(attendanceService.resultCorrections(users.member(), users.member().userId(), today))
                .hasSize(2).extracting(AttendanceService.ResultCorrection::previousStatusCode)
                .containsExactly("MISSING_BOTH", "NORMAL");
        assertThat(attendanceService.dailyResults(users.member(), today, today, null)).singleElement()
                .satisfies(result -> {
                    assertThat(result.statusCode()).isEqualTo("MISSING_OUT");
                    assertThat(result.clocks()).isEmpty();
                    assertThat(result.corrections()).hasSize(2);
                });
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.correctResult(users.member(), users.member().userId(), today, "NORMAL",
                        "成员越权", "member-correction")).getStatusCode().value()).isEqualTo(403);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.correctResult(users.owner(), foreign.member().userId(), today, "NORMAL",
                        "跨租户", "foreign-correction")).getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.resultCorrections(users.owner(), foreign.member().userId(), today))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE tenant_id = ? "
                + "AND event_type = 'ATTENDANCE_RESULT_CORRECTED'", Integer.class, users.owner().tenantId()))
                .isEqualTo(2);
    }

    @Test
    void summariesAggregatePersonalAndEnterpriseResultsWithCorrections() {
        Users users = users("att-summary-" + UUID.randomUUID());
        LocalDate today = LocalDate.now();
        AttendanceService.Shift shift = attendanceService.createShift(users.owner(), "汇总班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "summary-shift");
        attendanceService.createFixedGroup(users.owner(), "汇总组", shift.id(), today.minusDays(1),
                List.of(users.member().userId()), "summary-group");
        attendanceService.createCalendarDay(users.owner(), today, "WORKDAY", "汇总工作日", "summary-calendar");
        attendanceService.correctResult(users.owner(), users.member().userId(), today, "NORMAL",
                "汇总复核", "summary-correction");

        assertThat(attendanceService.resultSummary(users.member(), today, today, null)).singleElement()
                .satisfies(summary -> {
                    assertThat(summary.workingDays()).isEqualTo(1);
                    assertThat(summary.normalDays()).isEqualTo(1);
                    assertThat(summary.abnormalDays()).isZero();
                    assertThat(summary.correctedDays()).isEqualTo(1);
                    assertThat(summary.statusCounts()).containsEntry("NORMAL", 1L);
                });
        assertThat(attendanceService.resultSummary(users.owner(), today, today, null))
                .extracting(AttendanceService.ResultSummary::username).containsExactly("member", "owner");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> attendanceService.resultSummary(users.member(), today, today, users.owner().userId()))
                .getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void concurrentCorrectionsKeepAContinuousPreviousValueChain() throws Exception {
        Users users = users("att-corr-race-" + UUID.randomUUID());
        LocalDate today = LocalDate.now();
        AttendanceService.Shift shift = attendanceService.createShift(users.owner(), "并发纠正班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "race-shift");
        attendanceService.createFixedGroup(users.owner(), "并发纠正组", shift.id(), today.minusDays(1),
                List.of(users.member().userId()), "race-group");
        attendanceService.createCalendarDay(users.owner(), today, "WORKDAY", "并发工作日", "race-calendar");
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var normal = executor.submit(() -> {
                ready.countDown(); start.await();
                return attendanceService.correctResult(users.owner(), users.member().userId(), today, "NORMAL",
                        "并发纠正一", "race-one");
            });
            var missingOut = executor.submit(() -> {
                ready.countDown(); start.await();
                return attendanceService.correctResult(users.owner(), users.member().userId(), today, "MISSING_OUT",
                        "并发纠正二", "race-two");
            });
            ready.await();
            start.countDown();
            normal.get();
            missingOut.get();
        }
        List<AttendanceService.ResultCorrection> corrections = attendanceService.resultCorrections(users.owner(),
                users.member().userId(), today);
        assertThat(corrections).hasSize(2);
        assertThat(corrections.getFirst().previousStatusCode()).isEqualTo("MISSING_BOTH");
        assertThat(corrections.getLast().previousStatusCode()).isEqualTo(corrections.getFirst().correctedStatusCode());
    }

    @Test
    void approvedLeaveDebitsOnceChangesResultAndCancellationRestoresBalance() {
        Users users = users("att-leave-" + UUID.randomUUID());
        LocalDate workday = LocalDate.now();
        AttendanceService.Shift shift = attendanceService.createShift(users.owner(), "请假班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "leave-shift");
        attendanceService.createFixedGroup(users.owner(), "请假组", shift.id(), workday.minusDays(1),
                List.of(users.member().userId()), "leave-group");
        attendanceService.createCalendarDay(users.owner(), workday, "WORKDAY", "请假工作日", "leave-calendar");
        AttendanceWorkflowService.LeaveType type = workflowService.createLeaveType(users.owner(), "ANNUAL",
                "年假", 4800, false, 240, false, "leave-type");
        workflowService.setBalance(users.owner(), users.member().userId(), type.id(), workday.getYear(),
                4800, "初始化年度余额", "leave-balance");
        UUID definitionId = publishedTemplate(users.owner(), "LEAVE");

        AttendanceWorkflowService.LeaveRequest request = workflowService.applyLeave(users.member(), type.id(),
                workday, workday, "DAY", null, "家庭事务", definitionId, "leave-apply");
        assertThat(request.status()).isEqualTo("PENDING");
        ApprovalService.Task task = approvalService.tasks(users.owner()).stream()
                .filter(item -> item.instanceId().equals(request.approvalInstanceId())).findFirst().orElseThrow();
        approvalService.decide(users.owner(), task.id(), "APPROVE", "同意", "leave-approve");

        assertThat(workflowService.balances(users.member(), null, workday.getYear())).singleElement()
                .satisfies(balance -> {
                    assertThat(balance.usedMinutes()).isEqualTo(480);
                    assertThat(balance.remainingMinutes()).isEqualTo(4320);
                });
        assertThat(attendanceService.dailyResults(users.member(), workday, workday, null)).singleElement()
                .satisfies(result -> {
                    assertThat(result.statusCode()).isEqualTo("LEAVE");
                    assertThat(result.statusDescription()).contains("年假");
                    assertThat(result.clocks()).isEmpty();
                });
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM attendance_leave_balance_entries WHERE "
                + "leave_request_id = ? AND entry_type = 'DEBIT'", Integer.class, request.id())).isEqualTo(1);

        workflowService.cancelApprovedLeave(users.member(), request.id(), "行程取消", "CANCEL_APPROVED_LEAVE",
                "leave-cancel");
        assertThat(workflowService.balances(users.member(), null, workday.getYear())).singleElement()
                .extracting(AttendanceWorkflowService.LeaveBalance::usedMinutes).isEqualTo(0);
        assertThat(attendanceService.dailyResults(users.member(), workday, workday, null)).singleElement()
                .extracting(AttendanceService.DailyResult::statusCode).isEqualTo("MISSING_BOTH");
    }

    @Test
    void approvedCorrectionAppendsHistoryWithoutChangingRawClocksAndLimitsDuplicates() {
        Users users = users("att-request-" + UUID.randomUUID());
        LocalDate workday = LocalDate.now();
        AttendanceService.Shift shift = attendanceService.createShift(users.owner(), "补卡班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "request-shift");
        attendanceService.createFixedGroup(users.owner(), "补卡组", shift.id(), workday.minusDays(1),
                List.of(users.member().userId()), "request-group");
        attendanceService.createCalendarDay(users.owner(), workday, "WORKDAY", "补卡工作日", "request-calendar");
        UUID definitionId = publishedTemplate(users.owner(), "CLOCK_CORRECTION");
        AttendanceWorkflowService.CorrectionRequest request = workflowService.applyCorrection(users.member(),
                workday, "CLOCK_CORRECTION", "NORMAL", "忘记打卡，提交现场证明", definitionId,
                "correction-apply");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> workflowService.applyCorrection(users.member(), workday, "APPEAL", "NORMAL", "重复申请",
                        definitionId, "duplicate-request")).getStatusCode().value()).isEqualTo(409);
        ApprovalService.Task task = approvalService.tasks(users.owner()).stream()
                .filter(item -> item.instanceId().equals(request.approvalInstanceId())).findFirst().orElseThrow();
        approvalService.decide(users.owner(), task.id(), "APPROVE", "证明有效", "correction-approve");

        assertThat(attendanceService.resultCorrections(users.member(), users.member().userId(), workday))
                .singleElement().satisfies(correction -> {
                    assertThat(correction.previousStatusCode()).isEqualTo("MISSING_BOTH");
                    assertThat(correction.correctedStatusCode()).isEqualTo("NORMAL");
                });
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM attendance_clock_records WHERE tenant_id = ? "
                + "AND user_id = ? AND work_date = ?", Integer.class, users.owner().tenantId(),
                users.member().userId(), java.sql.Date.valueOf(workday))).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM attendance_result_corrections WHERE "
                + "source_approval_instance_id = ?", Integer.class, request.approvalInstanceId())).isEqualTo(1);
    }

    @Test
    void leaveAndCorrectionPermissionsAndBalanceShortageFailClosed() {
        Users users = users("att-workflow-boundary-" + UUID.randomUUID());
        Users foreign = users("att-workflow-foreign-" + UUID.randomUUID());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> workflowService.createLeaveType(users.member(), "BAD", "越权", 0, false, 60, false,
                        "member-type")).getStatusCode().value()).isEqualTo(403);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> workflowService.balances(users.member(), foreign.member().userId(), LocalDate.now().getYear()))
                .getStatusCode().value()).isEqualTo(403);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> workflowService.balances(users.owner(), foreign.member().userId(), LocalDate.now().getYear()))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> workflowService.updateRequestPolicy(users.member(), 30, 3, "member-policy"))
                .getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void departmentAndEnterpriseReportsDeduplicateMembersAndExportAudits() {
        Users users = users("att-report-" + UUID.randomUUID());
        LocalDate workday = LocalDate.now();
        UUID parent = UUID.randomUUID();
        UUID child = UUID.randomUUID();
        jdbc.update("INSERT INTO departments (id, tenant_id, name) VALUES (?, ?, '研发')", parent,
                users.owner().tenantId());
        jdbc.update("INSERT INTO departments (id, tenant_id, parent_id, name) VALUES (?, ?, ?, '后端')", child,
                users.owner().tenantId(), parent);
        jdbc.update("INSERT INTO department_memberships (tenant_id, department_id, user_id, is_primary) "
                + "VALUES (?, ?, ?, true)", users.owner().tenantId(), child, users.member().userId());
        AttendanceService.Shift shift = attendanceService.createShift(users.owner(), "报表班",
                LocalTime.of(9, 0), LocalTime.of(18, 0), 60, "report-shift");
        attendanceService.createFixedGroup(users.owner(), "报表组", shift.id(), workday.minusDays(1),
                List.of(users.member().userId()), "report-group");
        attendanceService.createCalendarDay(users.owner(), workday, "WORKDAY", "报表工作日", "report-calendar");

        AttendanceReportService.Report report = reportService.report(users.owner(), "DEPARTMENT", parent,
                workday, workday);
        assertThat(report.memberCount()).isEqualTo(1);
        assertThat(report.workingDays()).isEqualTo(1);
        assertThat(report.abnormalDays()).isEqualTo(1);
        AttendanceReportService.Export export = reportService.export(users.owner(), "DEPARTMENT", parent,
                workday, workday, "月度考勤核对", "EXPORT_ATTENDANCE_REPORT", "report-export");
        assertThat(export.content()).startsWith((byte) 'P', (byte) 'K');
        assertThat(export.rowCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM attendance_report_exports WHERE id = ? "
                + "AND reason = '月度考勤核对' AND request_id = 'report-export'", Integer.class, export.id()))
                .isEqualTo(1);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> reportService.report(users.member(), "DEPARTMENT", parent, workday, workday))
                .getStatusCode().value()).isEqualTo(403);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> reportService.export(users.owner(), "ENTERPRISE", null, workday, workday, "",
                        "EXPORT_ATTENDANCE_REPORT", "bad-export")).getStatusCode().value()).isEqualTo(400);
    }

    private UUID publishedTemplate(AuthPrincipal owner, String code) {
        ApprovalService.Definition definition = approvalService.copyTemplate(owner, code, "copy-" + code);
        return approvalService.publish(owner, definition.id(), "PUBLISH_APPROVAL_DEFINITION",
                "publish-" + code).id();
    }

    private void insertClock(Users users, UUID groupId, UUID shiftId, LocalDate date, String type,
            java.time.Instant instant) {
        jdbc.update("""
                INSERT INTO attendance_clock_records
                    (id, tenant_id, user_id, group_id, shift_id, work_date, clock_type, method,
                     wifi_identifier, location_label, note, privacy_acknowledged, clocked_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'WIFI', 'test-wifi', '', '', false, ?)
                """, UUID.randomUUID(), users.owner().tenantId(), users.member().userId(), groupId, shiftId,
                java.sql.Date.valueOf(date), type, java.sql.Timestamp.from(instant));
    }

    private AttendanceService.Shift foreignShift(Users users) {
        return attendanceService.createShift(users.owner(), "外部班", LocalTime.of(8, 0),
                LocalTime.of(17, 0), 60, "foreign-shift");
    }

    private Users users(String tenantCode) {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(tenantCode, tenantCode, "owner", "管理员",
                "strong-password-1", "bootstrap");
        AuthPrincipal owner = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "owner", "管理员",
                "TENANT_ADMIN");
        IdentityService.UserResult created = identityService.createUser(owner, "member", "成员",
                "strong-password-2", "create");
        IdentityService.LoginResult login = identityService.login(tenantCode, "member", "strong-password-2",
                "member-login");
        UUID deviceId = jdbc.queryForObject("SELECT device_id FROM auth_sessions WHERE id = ?", UUID.class,
                login.tokens().sessionId());
        AuthPrincipal member = new AuthPrincipal(owner.tenantId(), created.id(), created.username(),
                created.displayName(), created.role(), deviceId, login.tokens().sessionId());
        return new Users(owner, member);
    }

    private record Users(AuthPrincipal owner, AuthPrincipal member) { }
}
