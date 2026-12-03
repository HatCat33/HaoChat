package com.haochat.attendance.infrastructure;



import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import com.haochat.attendance.AttendanceService;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.audit.AuditLogPort;
import java.sql.Date;
import java.sql.Time;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JdbcAttendanceService extends AttendanceService {

    private final JdbcTemplate jdbc;
    private final AuditLogPort auditLog;

    public JdbcAttendanceService(JdbcTemplate jdbc, AuditLogPort auditLog) {
        this.jdbc = jdbc;
        this.auditLog = auditLog;
    }

    @Autowired
    public JdbcAttendanceService(AttendancePersistence persistence, AuditLogPort auditLog) {
        this(persistence.jdbc(), auditLog);
    }

    @Transactional
    public Shift createShift(AuthPrincipal actor, String name, LocalTime startTime, LocalTime endTime,
            int breakMinutes, String requestId) {
        return createShift(actor, name, "FIXED", startTime, endTime, null, null, breakMinutes, requestId);
    }

    @Transactional
    public Shift createShift(AuthPrincipal actor, String name, String shiftType, LocalTime startTime,
            LocalTime endTime, LocalTime latestStartTime, Integer requiredMinutes, int breakMinutes,
            String requestId) {
        requireAdmin(actor);
        String cleanName = required(name, "班次名称", 120);
        String cleanType = optional(shiftType, 20).isEmpty() ? "FIXED" : shiftType.trim().toUpperCase();
        if (!java.util.Set.of("FIXED", "FLEXIBLE").contains(cleanType)) {
            throw badRequest("班次类型只能是 FIXED 或 FLEXIBLE");
        }
        if (startTime == null) throw badRequest("开始时间不能为空");
        if (breakMinutes < 0 || breakMinutes > 480) throw badRequest("休息时长必须为 0 至 480 分钟");
        if ("FIXED".equals(cleanType)) {
            if (endTime == null || startTime.equals(endTime)) throw badRequest("固定班上下班时间不能为空且不能相同");
            if (latestStartTime != null || requiredMinutes != null) throw badRequest("固定班不能设置弹性开始窗口或应工作分钟");
        } else {
            if (endTime != null) throw badRequest("弹性班不设置固定下班时间");
            if (latestStartTime == null || latestStartTime.isBefore(startTime)) {
                throw badRequest("弹性班最晚开始时间不能早于最早开始时间");
            }
            if (requiredMinutes == null || requiredMinutes < 1 || requiredMinutes > 1440) {
                throw badRequest("弹性班应工作分钟必须为 1 至 1440");
            }
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO attendance_shifts
                        (id, tenant_id, name, shift_type, start_time, end_time, latest_start_time,
                         required_minutes, break_minutes, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, id, actor.tenantId(), cleanName, cleanType, Time.valueOf(startTime),
                    endTime == null ? null : Time.valueOf(endTime),
                    latestStartTime == null ? null : Time.valueOf(latestStartTime), requiredMinutes,
                    breakMinutes, actor.userId());
        } catch (org.springframework.dao.DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "班次名称已存在");
        }
        audit(actor, "ATTENDANCE_SHIFT_CREATED", "ATTENDANCE_SHIFT", id, requestId);
        return shift(actor, id);
    }

    public List<Shift> shifts(AuthPrincipal actor) {
        return jdbc.query("""
                SELECT id, name, shift_type, start_time, end_time, latest_start_time, required_minutes,
                       break_minutes, status, created_at
                FROM attendance_shifts WHERE tenant_id = ? ORDER BY created_at, id
                """, (rs, row) -> mapShift(rs),
                actor.tenantId());
    }

    @Transactional
    public Group createFixedGroup(AuthPrincipal actor, String name, UUID shiftId, LocalDate effectiveFrom,
            List<UUID> requestedUserIds, String requestId) {
        return createGroup(actor, name, "FIXED", shiftId, effectiveFrom, requestedUserIds, requestId);
    }

    @Transactional
    public Group createGroup(AuthPrincipal actor, String name, String groupType, UUID shiftId,
            LocalDate effectiveFrom, List<UUID> requestedUserIds, String requestId) {
        requireAdmin(actor);
        String cleanName = required(name, "考勤组名称", 120);
        String cleanType = optional(groupType, 20).isEmpty() ? "FIXED" : groupType.trim().toUpperCase();
        if (!java.util.Set.of("FIXED", "SCHEDULED", "FLEXIBLE").contains(cleanType)) {
            throw badRequest("考勤组类型只能是 FIXED、SCHEDULED 或 FLEXIBLE");
        }
        if (effectiveFrom == null) throw badRequest("生效日期不能为空");
        if ("SCHEDULED".equals(cleanType)) {
            if (shiftId != null) throw badRequest("排班考勤组创建时不绑定默认班次");
        } else {
            if (shiftId == null) throw badRequest("固定班或弹性班考勤组必须选择班次");
            List<String> shiftTypes = jdbc.query("""
                    SELECT shift_type FROM attendance_shifts
                    WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'
                    """, (rs, row) -> rs.getString("shift_type"), shiftId, actor.tenantId());
            if (shiftTypes.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "班次不存在");
            if (!cleanType.equals(shiftTypes.getFirst())) throw badRequest("考勤组类型必须与班次类型一致");
        }
        List<UUID> userIds = requestedUserIds == null ? List.of()
                : new ArrayList<>(new LinkedHashSet<>(requestedUserIds));
        if (userIds.isEmpty() || userIds.size() > 500) throw badRequest("考勤组成员必须为 1 至 500 人");
        Integer active = jdbc.queryForObject("""
                SELECT COUNT(*) FROM identity_user_projection WHERE tenant_id = ? AND status = 'ACTIVE' AND id = ANY (?::uuid[])
                """, Integer.class, actor.tenantId(), userIds.toArray(UUID[]::new));
        if (active == null || active != userIds.size()) throw badRequest("考勤组成员必须是本企业在职成员");
        for (UUID userId : userIds) {
            Boolean overlap = jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM attendance_group_members
                    WHERE tenant_id = ? AND user_id = ? AND (effective_to IS NULL OR effective_to >= ?))
                    """, Boolean.class, actor.tenantId(), userId, Date.valueOf(effectiveFrom));
            if (Boolean.TRUE.equals(overlap)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "成员已有与生效日期重叠的考勤组");
            }
        }
        UUID groupId = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO attendance_groups
                        (id, tenant_id, name, group_type, shift_id, effective_from, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, groupId, actor.tenantId(), cleanName, cleanType, shiftId,
                    Date.valueOf(effectiveFrom), actor.userId());
        } catch (org.springframework.dao.DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "同一生效日期的考勤组名称已存在");
        }
        for (UUID userId : userIds) {
            jdbc.update("""
                    INSERT INTO attendance_group_members
                        (tenant_id, group_id, user_id, effective_from, assigned_by)
                    VALUES (?, ?, ?, ?, ?)
                    """, actor.tenantId(), groupId, userId, Date.valueOf(effectiveFrom), actor.userId());
        }
        audit(actor, "ATTENDANCE_GROUP_CREATED", "ATTENDANCE_GROUP", groupId, requestId);
        return group(actor, groupId);
    }

    @Transactional
    public ScheduleDay createScheduleDay(AuthPrincipal actor, UUID groupId, LocalDate date, UUID shiftId,
            String requestId) {
        requireAdmin(actor);
        if (groupId == null || date == null || shiftId == null) throw badRequest("考勤组、日期和班次不能为空");
        List<LocalDate> groupDates = jdbc.query("""
                SELECT effective_from FROM attendance_groups
                WHERE id = ? AND tenant_id = ? AND group_type = 'SCHEDULED' AND status = 'ACTIVE'
                """, (rs, row) -> rs.getDate("effective_from").toLocalDate(), groupId, actor.tenantId());
        if (groupDates.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "排班考勤组不存在");
        if (date.isBefore(groupDates.getFirst())) throw badRequest("排班日期不能早于考勤组生效日期");
        Integer shiftCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM attendance_shifts
                WHERE id = ? AND tenant_id = ? AND shift_type = 'FIXED' AND status = 'ACTIVE'
                """, Integer.class, shiftId, actor.tenantId());
        if (shiftCount == null || shiftCount == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "可排班的固定班次不存在");
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO attendance_group_schedules
                        (id, tenant_id, group_id, work_date, shift_id, created_by,
                         device_id, session_id, request_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, id, actor.tenantId(), groupId, Date.valueOf(date), shiftId, actor.userId(),
                    actor.deviceId(), actor.sessionId(), requestId);
        } catch (org.springframework.dao.DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该考勤组当天已有排班，历史排班不能覆盖");
        }
        audit(actor, "ATTENDANCE_SCHEDULE_CREATED", "ATTENDANCE_SCHEDULE", id, requestId);
        return scheduleDay(actor, groupId, date);
    }

    public List<ScheduleDay> scheduleDays(AuthPrincipal actor, UUID groupId, LocalDate from, LocalDate to) {
        requireAdmin(actor);
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 365) {
            throw badRequest("排班查询起止日期无效或跨度超过 366 天");
        }
        requireScheduledGroup(actor, groupId);
        return jdbc.query("""
                SELECT sc.id, sc.group_id, sc.work_date, sc.shift_id, s.name shift_name,
                       s.start_time, s.end_time, sc.created_at
                FROM attendance_group_schedules sc
                JOIN attendance_shifts s ON s.id = sc.shift_id AND s.tenant_id = sc.tenant_id
                WHERE sc.tenant_id = ? AND sc.group_id = ? AND sc.work_date BETWEEN ? AND ?
                ORDER BY sc.work_date, sc.id
                """, (rs, row) -> mapScheduleDay(rs), actor.tenantId(), groupId,
                Date.valueOf(from), Date.valueOf(to));
    }

    public List<Group> groups(AuthPrincipal actor) {
        return jdbc.queryForList("SELECT id FROM attendance_groups WHERE tenant_id = ? ORDER BY effective_from, id",
                actor.tenantId()).stream().map(row -> group(actor, (UUID) row.get("id"))).toList();
    }

    @Transactional
    public CalendarDay createCalendarDay(AuthPrincipal actor, LocalDate date, String dayType, String name,
            String requestId) {
        requireAdmin(actor);
        if (date == null) throw badRequest("日历日期不能为空");
        String cleanType = required(dayType, "日期类型", 20).toUpperCase();
        if (!java.util.Set.of("WORKDAY", "REST_DAY", "PUBLIC_HOLIDAY").contains(cleanType)) {
            throw badRequest("日期类型只能是 WORKDAY、REST_DAY 或 PUBLIC_HOLIDAY");
        }
        String cleanName = required(name, "日期名称", 120);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO attendance_calendar_days
                        (id, tenant_id, calendar_date, day_type, name, created_by,
                         device_id, session_id, request_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, id, actor.tenantId(), Date.valueOf(date), cleanType, cleanName, actor.userId(),
                    actor.deviceId(), actor.sessionId(), requestId);
        } catch (org.springframework.dao.DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该日期已有日历规则，历史规则不能覆盖");
        }
        audit(actor, "ATTENDANCE_CALENDAR_DAY_CREATED", "ATTENDANCE_CALENDAR_DAY", id, requestId);
        return calendarDay(actor, date);
    }

    public List<CalendarDay> calendarDays(AuthPrincipal actor, LocalDate from, LocalDate to) {
        requireAdmin(actor);
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 365) {
            throw badRequest("日历查询起止日期无效或跨度超过 366 天");
        }
        return jdbc.query("""
                SELECT id, calendar_date, day_type, name, created_at
                FROM attendance_calendar_days
                WHERE tenant_id = ? AND calendar_date BETWEEN ? AND ?
                ORDER BY calendar_date, id
                """, (rs, row) -> new CalendarDay(rs.getObject("id", UUID.class),
                rs.getDate("calendar_date").toLocalDate(), rs.getString("day_type"), rs.getString("name"),
                "EXPLICIT", !"WORKDAY".equals(rs.getString("day_type")),
                rs.getTimestamp("created_at").toInstant()), actor.tenantId(), Date.valueOf(from), Date.valueOf(to));
    }

    public Today today(AuthPrincipal actor) {
        LocalDate date = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        CalendarDay calendarDay = calendarDay(actor, date);
        List<java.util.Map<String, Object>> assignments = jdbc.queryForList("""
                SELECT g.id group_id, g.name group_name, g.group_type,
                       s.id shift_id, s.name shift_name, s.shift_type,
                       s.start_time, s.end_time, s.latest_start_time, s.required_minutes, s.break_minutes
                FROM attendance_group_members m
                JOIN attendance_groups g ON g.id = m.group_id AND g.tenant_id = m.tenant_id
                LEFT JOIN attendance_group_schedules sc ON sc.group_id = g.id AND sc.tenant_id = g.tenant_id
                    AND sc.work_date = ?
                LEFT JOIN attendance_shifts s ON s.id = COALESCE(g.shift_id, sc.shift_id)
                    AND s.tenant_id = g.tenant_id
                WHERE m.tenant_id = ? AND m.user_id = ? AND g.status = 'ACTIVE' AND s.status = 'ACTIVE'
                    AND m.effective_from <= ? AND (m.effective_to IS NULL OR m.effective_to >= ?)
                ORDER BY m.effective_from DESC LIMIT 1
                """, Date.valueOf(date), actor.tenantId(), actor.userId(), Date.valueOf(date), Date.valueOf(date));
        if (assignments.isEmpty()) {
            Boolean scheduledWithoutShift = jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM attendance_group_members m
                    JOIN attendance_groups g ON g.id = m.group_id AND g.tenant_id = m.tenant_id
                    WHERE m.tenant_id = ? AND m.user_id = ? AND g.group_type = 'SCHEDULED'
                        AND g.status = 'ACTIVE' AND m.effective_from <= ?
                        AND (m.effective_to IS NULL OR m.effective_to >= ?))
                    """, Boolean.class, actor.tenantId(), actor.userId(), Date.valueOf(date), Date.valueOf(date));
            String reason = Boolean.TRUE.equals(scheduledWithoutShift) ? "今天尚未安排班次" : "今天没有生效的考勤组";
            return new Today(date, calendarDay, null, reason, clockRecordsForMember(actor, date));
        }
        var row = assignments.getFirst();
        Assignment assignment = new Assignment((UUID) row.get("group_id"), (String) row.get("group_name"),
                (String) row.get("group_type"), (UUID) row.get("shift_id"), (String) row.get("shift_name"),
                (String) row.get("shift_type"), ((Time) row.get("start_time")).toLocalTime(),
                row.get("end_time") == null ? null : ((Time) row.get("end_time")).toLocalTime(),
                row.get("latest_start_time") == null ? null : ((Time) row.get("latest_start_time")).toLocalTime(),
                row.get("required_minutes") == null ? null : ((Number) row.get("required_minutes")).intValue(),
                ((Number) row.get("break_minutes")).intValue());
        return new Today(date, calendarDay, assignment, null, clockRecordsForMember(actor, date));
    }

    private List<ClockRecord> clockRecordsForMember(AuthPrincipal actor, LocalDate date) {
        return jdbc.query("""
                SELECT r.id, r.user_id, u.username, u.display_name, r.work_date, r.clock_type, r.method,
                       r.wifi_identifier, r.latitude, r.longitude, r.location_label, r.note,
                       r.privacy_acknowledged, r.clocked_at
                FROM attendance_clock_records r
                JOIN identity_user_projection u ON u.tenant_id = r.tenant_id AND u.id = r.user_id
                WHERE r.tenant_id = ? AND r.user_id = ? AND r.work_date = ?
                ORDER BY clocked_at, id
                """, (rs, number) -> new ClockRecord(rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getString("username"), rs.getString("display_name"),
                rs.getDate("work_date").toLocalDate(), rs.getString("clock_type"), rs.getString("method"),
                rs.getString("wifi_identifier"), rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"),
                rs.getString("location_label"), rs.getString("note"), rs.getBoolean("privacy_acknowledged"),
                rs.getTimestamp("clocked_at").toInstant()), actor.tenantId(), actor.userId(), Date.valueOf(date));
    }

    @Transactional
    public Today clock(AuthPrincipal actor, String clockType, String method, String wifiIdentifier,
            BigDecimal latitude, BigDecimal longitude, String locationLabel, String note,
            boolean privacyAcknowledged, String requestId) {
        String cleanClockType = required(clockType, "打卡类型", 20).toUpperCase();
        String cleanMethod = required(method, "打卡方式", 20).toUpperCase();
        if (!java.util.Set.of("IN", "OUT").contains(cleanClockType)) throw badRequest("打卡类型只能是 IN 或 OUT");
        if (!java.util.Set.of("WIFI", "FIELD").contains(cleanMethod)) throw badRequest("打卡方式只能是 WIFI 或 FIELD");
        Today today = today(actor);
        if (today.assignment() == null) throw new ResponseStatusException(HttpStatus.CONFLICT, today.assignmentReason());
        if (today.calendarDay().nonWorking()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "今天是" + today.calendarDay().name() + "，无需打卡");
        }
        String cleanWifi = null;
        BigDecimal cleanLatitude = null;
        BigDecimal cleanLongitude = null;
        String cleanLocation = "";
        if ("WIFI".equals(cleanMethod)) {
            if (latitude != null || longitude != null || !optional(locationLabel, 200).isEmpty()) {
                throw badRequest("Wi-Fi 打卡不能提交经纬度或外勤地点");
            }
            cleanWifi = required(wifiIdentifier, "Wi-Fi 标识", 120);
        } else {
            if (!optional(wifiIdentifier, 120).isEmpty()) {
                throw badRequest("外勤打卡不能提交 Wi-Fi 标识");
            }
            if (!privacyAcknowledged) throw badRequest("外勤打卡前必须确认一次性定位用途和保存范围");
            if (latitude == null || longitude == null || latitude.compareTo(BigDecimal.valueOf(-90)) < 0
                    || latitude.compareTo(BigDecimal.valueOf(90)) > 0
                    || longitude.compareTo(BigDecimal.valueOf(-180)) < 0
                    || longitude.compareTo(BigDecimal.valueOf(180)) > 0) {
                throw badRequest("外勤经纬度无效");
            }
            cleanLatitude = latitude.setScale(6, java.math.RoundingMode.HALF_UP);
            cleanLongitude = longitude.setScale(6, java.math.RoundingMode.HALF_UP);
            cleanLocation = required(locationLabel, "外勤地点", 200);
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO attendance_clock_records
                        (id, tenant_id, user_id, group_id, shift_id, work_date, clock_type, method,
                         wifi_identifier, latitude, longitude, location_label, note, privacy_acknowledged,
                         device_id, session_id, request_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, id, actor.tenantId(), actor.userId(), today.assignment().groupId(),
                    today.assignment().shiftId(), Date.valueOf(today.date()), cleanClockType, cleanMethod, cleanWifi,
                    cleanLatitude, cleanLongitude, cleanLocation, optional(note, 500), privacyAcknowledged,
                    actor.deviceId(), actor.sessionId(), requestId);
        } catch (org.springframework.dao.DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "今天已完成该类型打卡");
        }
        audit(actor, "ATTENDANCE_CLOCK_RECORDED", "ATTENDANCE_CLOCK", id, requestId);
        return today(actor);
    }

    public List<ClockRecord> clockRecords(AuthPrincipal actor, LocalDate date) {
        requireAdmin(actor);
        if (date == null) throw badRequest("查询日期不能为空");
        return jdbc.query("""
                SELECT r.id, r.user_id, u.username, u.display_name, r.work_date, r.clock_type, r.method,
                       r.wifi_identifier, r.latitude, r.longitude, r.location_label, r.note,
                       r.privacy_acknowledged, r.clocked_at
                FROM attendance_clock_records r
                JOIN identity_user_projection u ON u.tenant_id = r.tenant_id AND u.id = r.user_id
                WHERE r.tenant_id = ? AND r.work_date = ? ORDER BY r.clocked_at, r.id
                """, (rs, number) -> new ClockRecord(rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getString("username"), rs.getString("display_name"),
                rs.getDate("work_date").toLocalDate(), rs.getString("clock_type"), rs.getString("method"),
                rs.getString("wifi_identifier"), rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"),
                rs.getString("location_label"), rs.getString("note"), rs.getBoolean("privacy_acknowledged"),
                rs.getTimestamp("clocked_at").toInstant()), actor.tenantId(), Date.valueOf(date));
    }

    public List<DailyResult> dailyResults(AuthPrincipal actor, LocalDate from, LocalDate to, UUID requestedUserId) {
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 30) {
            throw badRequest("考勤结果起止日期无效或跨度超过 31 天");
        }
        UUID userId = requestedUserId == null && !actor.isTenantAdmin() ? actor.userId() : requestedUserId;
        if (!actor.isTenantAdmin() && !actor.userId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "普通成员只能查看本人考勤结果");
        }
        List<java.util.Map<String, Object>> users = userId == null ? jdbc.queryForList("""
                SELECT id, username, display_name FROM identity_user_projection
                WHERE tenant_id = ? AND status = 'ACTIVE' ORDER BY display_name, id
                """, actor.tenantId()) : jdbc.queryForList("""
                SELECT id, username, display_name FROM identity_user_projection
                WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE'
                """, actor.tenantId(), userId);
        if (users.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "成员不存在");
        List<DailyResult> results = new ArrayList<>();
        for (var user : users) {
            UUID resultUserId = (UUID) user.get("id");
            for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
                results.add(dailyResult(actor, resultUserId, (String) user.get("username"),
                        (String) user.get("display_name"), date));
            }
        }
        return results;
    }

    public List<ResultSummary> resultSummary(AuthPrincipal actor, LocalDate from, LocalDate to,
            UUID requestedUserId) {
        List<DailyResult> results = dailyResults(actor, from, to, requestedUserId);
        java.util.Map<UUID, List<DailyResult>> byUser = new LinkedHashMap<>();
        for (DailyResult result : results) byUser.computeIfAbsent(result.userId(), ignored -> new ArrayList<>()).add(result);
        List<ResultSummary> summaries = new ArrayList<>();
        for (List<DailyResult> rows : byUser.values()) {
            DailyResult first = rows.getFirst();
            long nonWorking = rows.stream().filter(row -> "NON_WORKING".equals(row.statusCode())).count();
            long unassigned = rows.stream().filter(row -> "UNASSIGNED".equals(row.statusCode())).count();
            long normal = rows.stream().filter(row -> "NORMAL".equals(row.statusCode())).count();
            long leave = rows.stream().filter(row -> "LEAVE".equals(row.statusCode())).count();
            long working = rows.size() - nonWorking - unassigned;
            long abnormal = working - normal - leave;
            long corrected = rows.stream().filter(row -> !row.corrections().isEmpty()).count();
            java.util.Map<String, Long> statusCounts = new LinkedHashMap<>();
            for (DailyResult row : rows) statusCounts.merge(row.statusCode(), 1L, Long::sum);
            summaries.add(new ResultSummary(first.userId(), first.username(), first.displayName(), from, to,
                    rows.size(), working, normal, abnormal, leave, nonWorking, unassigned, corrected, statusCounts));
        }
        return summaries;
    }

    @Transactional
    public DailyResult correctResult(AuthPrincipal actor, UUID userId, LocalDate date, String statusCode,
            String reason, String requestId) {
        requireAdmin(actor);
        if (userId == null || date == null) throw badRequest("成员和纠正日期不能为空");
        List<UUID> lockedUsers = jdbc.query("""
                SELECT id FROM identity_user_projection WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE' FOR UPDATE
                """, (rs, row) -> rs.getObject("id", UUID.class), actor.tenantId(), userId);
        if (lockedUsers.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "成员不存在");
        String cleanStatus = required(statusCode, "纠正状态", 40).toUpperCase();
        if (!java.util.Set.of("NORMAL", "LATE", "EARLY", "LATE_EARLY", "MISSING_IN", "MISSING_OUT",
                "MISSING_BOTH", "INSUFFICIENT_MINUTES", "LATE_INSUFFICIENT").contains(cleanStatus)) {
            throw badRequest("纠正状态不是允许的考勤状态");
        }
        String cleanReason = required(reason, "纠正原因", 500);
        DailyResult current = dailyResults(actor, date, date, userId).getFirst();
        if (current.calendarDay().nonWorking() || current.shiftId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "无需考勤或未排班结果不能人工纠正");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO attendance_result_corrections
                    (id, tenant_id, user_id, work_date, previous_status_code, corrected_status_code,
                     reason, created_by, device_id, session_id, request_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, actor.tenantId(), userId, Date.valueOf(date), current.statusCode(), cleanStatus,
                cleanReason, actor.userId(), actor.deviceId(), actor.sessionId(), requestId);
        audit(actor, "ATTENDANCE_RESULT_CORRECTED", "ATTENDANCE_RESULT_CORRECTION", id, requestId);
        return dailyResult(actor, userId, current.username(), current.displayName(), date);
    }

    public List<ResultCorrection> resultCorrections(AuthPrincipal actor, UUID requestedUserId, LocalDate date) {
        if (requestedUserId == null || date == null) throw badRequest("成员和查询日期不能为空");
        if (!actor.isTenantAdmin() && !actor.userId().equals(requestedUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "普通成员只能查看本人纠正历史");
        }
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM identity_user_projection WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE'",
                Integer.class, actor.tenantId(), requestedUserId);
        if (exists == null || exists == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "成员不存在");
        return correctionRows(actor.tenantId(), requestedUserId, date);
    }

    private List<ResultCorrection> correctionRows(UUID tenantId, UUID requestedUserId, LocalDate date) {
        return jdbc.query("""
                SELECT c.id, c.user_id, c.work_date, c.previous_status_code, c.corrected_status_code,
                       c.reason, c.created_by, u.display_name created_by_name, c.created_at
                FROM attendance_result_corrections c
                JOIN identity_user_projection u ON u.id = c.created_by AND u.tenant_id = c.tenant_id
                WHERE c.tenant_id = ? AND c.user_id = ? AND c.work_date = ?
                ORDER BY c.correction_order
                """, (rs, row) -> new ResultCorrection(rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getDate("work_date").toLocalDate(),
                rs.getString("previous_status_code"), rs.getString("corrected_status_code"),
                rs.getString("reason"), rs.getObject("created_by", UUID.class),
                rs.getString("created_by_name"), rs.getTimestamp("created_at").toInstant()),
                tenantId, requestedUserId, Date.valueOf(date));
    }

    private DailyResult dailyResult(AuthPrincipal actor, UUID userId, String username, String displayName,
            LocalDate date) {
        CalendarDay calendar = calendarDay(actor, date);
        if (calendar.nonWorking()) {
            return new DailyResult(userId, username, displayName, date, calendar, null, null, null,
                    null, null, "NON_WORKING", "无需考勤", List.of(), List.of());
        }
        List<java.util.Map<String, Object>> rows = jdbc.queryForList("""
                SELECT g.id group_id, g.name group_name, g.group_type,
                       s.id shift_id, s.name shift_name, s.shift_type, s.start_time, s.end_time,
                       s.latest_start_time, s.required_minutes
                FROM attendance_group_members m
                JOIN attendance_groups g ON g.id = m.group_id AND g.tenant_id = m.tenant_id
                LEFT JOIN attendance_group_schedules sc ON sc.group_id = g.id AND sc.tenant_id = g.tenant_id
                    AND sc.work_date = ?
                LEFT JOIN attendance_shifts s ON s.id = COALESCE(g.shift_id, sc.shift_id)
                    AND s.tenant_id = g.tenant_id AND s.status = 'ACTIVE'
                WHERE m.tenant_id = ? AND m.user_id = ? AND g.status = 'ACTIVE'
                    AND m.effective_from <= ? AND (m.effective_to IS NULL OR m.effective_to >= ?)
                ORDER BY m.effective_from DESC LIMIT 1
                """, Date.valueOf(date), actor.tenantId(), userId, Date.valueOf(date), Date.valueOf(date));
        if (rows.isEmpty() || rows.getFirst().get("shift_id") == null) {
            return new DailyResult(userId, username, displayName, date, calendar, null, null, null,
                    null, null, "UNASSIGNED", "未安排班次", List.of(), List.of());
        }
        var row = rows.getFirst();
        List<java.util.Map<String, Object>> leaveRows = jdbc.queryForList("""
                SELECT r.id, r.approval_instance_id, t.name leave_type_name
                FROM attendance_leave_requests r
                JOIN attendance_leave_types t ON t.id = r.leave_type_id AND t.tenant_id = r.tenant_id
                WHERE r.tenant_id = ? AND r.user_id = ? AND r.status = 'APPROVED'
                  AND r.start_date <= ? AND r.end_date >= ?
                ORDER BY r.applied_at DESC LIMIT 1
                """, actor.tenantId(), userId, Date.valueOf(date), Date.valueOf(date));
        List<ResultClock> clocks = jdbc.query("""
                SELECT id, clock_type, clocked_at FROM attendance_clock_records
                WHERE tenant_id = ? AND user_id = ? AND work_date = ? ORDER BY clocked_at, id
                """, (rs, number) -> new ResultClock(rs.getObject("id", UUID.class), rs.getString("clock_type"),
                rs.getTimestamp("clocked_at").toInstant()), actor.tenantId(), userId, Date.valueOf(date));
        Instant in = clocks.stream().filter(clock -> "IN".equals(clock.clockType())).map(ResultClock::clockedAt)
                .min(Instant::compareTo).orElse(null);
        Instant out = clocks.stream().filter(clock -> "OUT".equals(clock.clockType())).map(ResultClock::clockedAt)
                .max(Instant::compareTo).orElse(null);
        String code;
        String description;
        if (!leaveRows.isEmpty()) {
            code = "LEAVE";
            description = "请假（" + leaveRows.getFirst().get("leave_type_name") + "）";
        } else if (in == null && out == null) {
            code = "MISSING_BOTH"; description = "缺上班卡、缺下班卡";
        } else if (in == null) {
            code = "MISSING_IN"; description = "缺上班卡";
        } else if (out == null) {
            code = "MISSING_OUT"; description = "缺下班卡";
        } else {
            ZoneId zone = ZoneId.of("Asia/Shanghai");
            LocalTime inTime = ZonedDateTime.ofInstant(in, zone).toLocalTime();
            LocalTime outTime = ZonedDateTime.ofInstant(out, zone).toLocalTime();
            boolean flexible = "FLEXIBLE".equals(row.get("shift_type"));
            LocalTime lateLimit = flexible ? ((Time) row.get("latest_start_time")).toLocalTime()
                    : ((Time) row.get("start_time")).toLocalTime();
            boolean late = inTime.isAfter(lateLimit);
            if (flexible) {
                long minutes = Duration.between(in, out).toMinutes();
                boolean insufficient = minutes < ((Number) row.get("required_minutes")).longValue();
                code = late && insufficient ? "LATE_INSUFFICIENT" : late ? "LATE"
                        : insufficient ? "INSUFFICIENT_MINUTES" : "NORMAL";
                description = late && insufficient ? "迟到、工时不足" : late ? "迟到"
                        : insufficient ? "工时不足" : "正常";
            } else {
                boolean early = outTime.isBefore(((Time) row.get("end_time")).toLocalTime());
                code = late && early ? "LATE_EARLY" : late ? "LATE" : early ? "EARLY" : "NORMAL";
                description = late && early ? "迟到、早退" : late ? "迟到" : early ? "早退" : "正常";
            }
        }
        List<ResultCorrection> corrections = correctionRows(actor.tenantId(), userId, date);
        if (!corrections.isEmpty()) {
            code = corrections.getLast().correctedStatusCode();
            description = statusDescription(code) + "（人工纠正）";
        }
        return new DailyResult(userId, username, displayName, date, calendar, (UUID) row.get("group_id"),
                (String) row.get("group_name"), (String) row.get("group_type"), (UUID) row.get("shift_id"),
                (String) row.get("shift_name"), code, description, clocks, corrections);
    }

    private String statusDescription(String code) {
        return switch (code) {
            case "NORMAL" -> "正常";
            case "LATE" -> "迟到";
            case "EARLY" -> "早退";
            case "LATE_EARLY" -> "迟到、早退";
            case "MISSING_IN" -> "缺上班卡";
            case "MISSING_OUT" -> "缺下班卡";
            case "MISSING_BOTH" -> "缺上班卡、缺下班卡";
            case "INSUFFICIENT_MINUTES" -> "工时不足";
            case "LATE_INSUFFICIENT" -> "迟到、工时不足";
            case "LEAVE" -> "请假";
            default -> throw badRequest("未知考勤状态");
        };
    }

    private Shift shift(AuthPrincipal actor, UUID id) {
        List<Shift> rows = jdbc.query("""
                SELECT id, name, shift_type, start_time, end_time, latest_start_time, required_minutes,
                       break_minutes, status, created_at
                FROM attendance_shifts WHERE id = ? AND tenant_id = ?
                """, (rs, row) -> mapShift(rs),
                id, actor.tenantId());
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "班次不存在");
        return rows.getFirst();
    }

    private CalendarDay calendarDay(AuthPrincipal actor, LocalDate date) {
        List<CalendarDay> rows = jdbc.query("""
                SELECT id, calendar_date, day_type, name, created_at
                FROM attendance_calendar_days WHERE tenant_id = ? AND calendar_date = ?
                """, (rs, row) -> new CalendarDay(rs.getObject("id", UUID.class),
                rs.getDate("calendar_date").toLocalDate(), rs.getString("day_type"), rs.getString("name"),
                "EXPLICIT", !"WORKDAY".equals(rs.getString("day_type")),
                rs.getTimestamp("created_at").toInstant()), actor.tenantId(), Date.valueOf(date));
        if (!rows.isEmpty()) return rows.getFirst();
        boolean weekend = date.getDayOfWeek() == java.time.DayOfWeek.SATURDAY
                || date.getDayOfWeek() == java.time.DayOfWeek.SUNDAY;
        return new CalendarDay(null, date, weekend ? "REST_DAY" : "WORKDAY",
                weekend ? "周末休息日" : "工作日", "WEEKDAY_DEFAULT", weekend, null);
    }

    private Group group(AuthPrincipal actor, UUID id) {
        List<java.util.Map<String, Object>> rows = jdbc.queryForList("""
                SELECT g.id, g.name, g.group_type, g.effective_from, g.status, s.id shift_id, s.name shift_name,
                       s.shift_type, s.start_time, s.end_time, s.latest_start_time, s.required_minutes,
                       s.break_minutes
                FROM attendance_groups g LEFT JOIN attendance_shifts s
                    ON s.id = g.shift_id AND s.tenant_id = g.tenant_id
                WHERE g.id = ? AND g.tenant_id = ?
                """, id, actor.tenantId());
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "考勤组不存在");
        var row = rows.getFirst();
        List<Member> members = jdbc.query("""
                SELECT m.user_id, u.display_name, m.effective_from, m.effective_to
                FROM attendance_group_members m JOIN identity_user_projection u ON u.id = m.user_id AND u.tenant_id = m.tenant_id
                WHERE m.tenant_id = ? AND m.group_id = ? ORDER BY u.display_name, m.user_id
                """, (rs, number) -> new Member(rs.getObject("user_id", UUID.class), rs.getString("display_name"),
                rs.getDate("effective_from").toLocalDate(),
                rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate()),
                actor.tenantId(), id);
        return new Group((UUID) row.get("id"), (String) row.get("name"), (String) row.get("group_type"),
                (UUID) row.get("shift_id"), (String) row.get("shift_name"),
                row.get("start_time") == null ? null : ((Time) row.get("start_time")).toLocalTime(),
                row.get("end_time") == null ? null : ((Time) row.get("end_time")).toLocalTime(),
                row.get("latest_start_time") == null ? null : ((Time) row.get("latest_start_time")).toLocalTime(),
                row.get("required_minutes") == null ? null : ((Number) row.get("required_minutes")).intValue(),
                row.get("break_minutes") == null ? 0 : ((Number) row.get("break_minutes")).intValue(),
                ((Date) row.get("effective_from")).toLocalDate(), (String) row.get("status"), members);
    }

    private void requireScheduledGroup(AuthPrincipal actor, UUID groupId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM attendance_groups
                WHERE id = ? AND tenant_id = ? AND group_type = 'SCHEDULED' AND status = 'ACTIVE'
                """, Integer.class, groupId, actor.tenantId());
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "排班考勤组不存在");
    }

    private ScheduleDay scheduleDay(AuthPrincipal actor, UUID groupId, LocalDate date) {
        List<ScheduleDay> rows = jdbc.query("""
                SELECT sc.id, sc.group_id, sc.work_date, sc.shift_id, s.name shift_name,
                       s.start_time, s.end_time, sc.created_at
                FROM attendance_group_schedules sc
                JOIN attendance_shifts s ON s.id = sc.shift_id AND s.tenant_id = sc.tenant_id
                WHERE sc.tenant_id = ? AND sc.group_id = ? AND sc.work_date = ?
                """, (rs, row) -> mapScheduleDay(rs), actor.tenantId(), groupId, Date.valueOf(date));
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "排班不存在");
        return rows.getFirst();
    }

    private ScheduleDay mapScheduleDay(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ScheduleDay(rs.getObject("id", UUID.class), rs.getObject("group_id", UUID.class),
                rs.getDate("work_date").toLocalDate(), rs.getObject("shift_id", UUID.class),
                rs.getString("shift_name"), rs.getTime("start_time").toLocalTime(),
                rs.getTime("end_time").toLocalTime(), rs.getTimestamp("created_at").toInstant());
    }

    private Shift mapShift(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Shift(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("shift_type"),
                rs.getTime("start_time").toLocalTime(),
                rs.getTime("end_time") == null ? null : rs.getTime("end_time").toLocalTime(),
                rs.getTime("latest_start_time") == null ? null : rs.getTime("latest_start_time").toLocalTime(),
                (Integer) rs.getObject("required_minutes"), rs.getInt("break_minutes"), rs.getString("status"),
                rs.getTimestamp("created_at").toInstant());
    }

    private void requireAdmin(AuthPrincipal actor) {
        if (!actor.isTenantAdmin()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅企业管理员可管理考勤规则");
    }

    private String required(String value, String label, int max) {
        String clean = value == null ? "" : value.trim();
        if (clean.isEmpty() || clean.length() > max) throw badRequest(label + "不能为空且不能超过 " + max + " 个字符");
        return clean;
    }

    private String optional(String value, int max) {
        String clean = value == null ? "" : value.trim();
        if (clean.length() > max) throw badRequest("内容不能超过 " + max + " 个字符");
        return clean;
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private void audit(AuthPrincipal actor, String event, String targetType, UUID targetId, String requestId) {
        auditLog.append(actor, event, targetType, targetId, requestId);
    }

    
    
    
    
    
    
    
    
    
    
    
    
}
