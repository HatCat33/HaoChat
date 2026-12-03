package com.haochat.attendance.infrastructure;



import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import com.haochat.attendance.AttendanceWorkflowService;
import com.haochat.attendance.AttendanceService;
import com.haochat.approval.api.ApprovalStatusChanged;
import com.haochat.approval.api.ApprovalWorkflowGateway;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.audit.AuditLogPort;
import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JdbcAttendanceWorkflowService extends AttendanceWorkflowService {

    private static final Set<String> CORRECTABLE = Set.of("LATE", "EARLY", "LATE_EARLY", "MISSING_IN",
            "MISSING_OUT", "MISSING_BOTH", "INSUFFICIENT_MINUTES", "LATE_INSUFFICIENT");
    private static final Set<String> TARGET_STATUSES = Set.of("NORMAL", "LATE", "EARLY", "LATE_EARLY",
            "MISSING_IN", "MISSING_OUT", "MISSING_BOTH", "INSUFFICIENT_MINUTES", "LATE_INSUFFICIENT");

    private final JdbcTemplate jdbc;
    private final AttendanceService attendance;
    private final ApprovalWorkflowGateway approvals;
    private final AuditLogPort auditLog;

    public JdbcAttendanceWorkflowService(JdbcTemplate jdbc, AttendanceService attendance,
            ApprovalWorkflowGateway approvals, AuditLogPort auditLog) {
        this.jdbc = jdbc;
        this.attendance = attendance;
        this.approvals = approvals;
        this.auditLog = auditLog;
    }

    @Autowired
    public JdbcAttendanceWorkflowService(AttendancePersistence persistence, AttendanceService attendance,
            ApprovalWorkflowGateway approvals, AuditLogPort auditLog) {
        this(persistence.jdbc(), attendance, approvals, auditLog);
    }

    @Transactional
    public LeaveType createLeaveType(AuthPrincipal actor, String code, String name, int allowanceMinutes,
            boolean allowOverdraft, int minimumUnitMinutes, boolean proofRequired, String requestId) {
        requireAdmin(actor);
        String cleanCode = required(code, "假期类型代码", 40).toUpperCase();
        if (!cleanCode.matches("[A-Z][A-Z0-9_]{1,39}")) throw badRequest("假期类型代码格式无效");
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO attendance_leave_types
                        (id, tenant_id, code, name, annual_allowance_minutes, allow_overdraft,
                         minimum_unit_minutes, proof_required, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, id, actor.tenantId(), cleanCode, required(name, "假期类型名称", 120), allowanceMinutes,
                    allowOverdraft, minimumUnitMinutes, proofRequired, actor.userId());
        } catch (org.springframework.dao.DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "假期类型代码已存在");
        }
        audit(actor, "ATTENDANCE_LEAVE_TYPE_CREATED", "ATTENDANCE_LEAVE_TYPE", id, requestId);
        return leaveType(actor, id);
    }

    public List<LeaveType> leaveTypes(AuthPrincipal actor) {
        return jdbc.query("""
                SELECT id, code, name, annual_allowance_minutes, allow_overdraft, minimum_unit_minutes,
                       proof_required, status, created_at
                FROM attendance_leave_types WHERE tenant_id = ? ORDER BY status, name, id
                """, (rs, row) -> new LeaveType(rs.getObject("id", UUID.class), rs.getString("code"),
                rs.getString("name"), rs.getInt("annual_allowance_minutes"), rs.getBoolean("allow_overdraft"),
                rs.getInt("minimum_unit_minutes"), rs.getBoolean("proof_required"), rs.getString("status"),
                rs.getTimestamp("created_at").toInstant()), actor.tenantId());
    }

    @Transactional
    public LeaveBalance setBalance(AuthPrincipal actor, UUID userId, UUID leaveTypeId, int year,
            int allocatedMinutes, String reason, String requestId) {
        requireAdmin(actor);
        requireUser(actor.tenantId(), userId);
        LeaveType type = leaveType(actor, leaveTypeId);
        if (year < 2000 || year > 2200 || allocatedMinutes < 0 || allocatedMinutes > 1000000) {
            throw badRequest("余额年度或分钟数无效");
        }
        UUID balanceId = jdbc.query("SELECT id FROM attendance_leave_balances WHERE tenant_id = ? AND user_id = ? "
                + "AND leave_type_id = ? AND balance_year = ? FOR UPDATE",
                (rs, row) -> rs.getObject("id", UUID.class), actor.tenantId(), userId, leaveTypeId, year)
                .stream().findFirst().orElse(UUID.randomUUID());
        List<Integer> beforeRows = jdbc.queryForList("SELECT allocated_minutes FROM attendance_leave_balances "
                + "WHERE id = ?", Integer.class, balanceId);
        int before = beforeRows.isEmpty() ? 0 : beforeRows.getFirst();
        jdbc.update("""
                INSERT INTO attendance_leave_balances
                    (id, tenant_id, user_id, leave_type_id, balance_year, allocated_minutes)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, user_id, leave_type_id, balance_year)
                DO UPDATE SET allocated_minutes = EXCLUDED.allocated_minutes, version = attendance_leave_balances.version + 1,
                    updated_at = CURRENT_TIMESTAMP
                """, balanceId, actor.tenantId(), userId, type.id(), year, allocatedMinutes);
        jdbc.update("""
                INSERT INTO attendance_leave_balance_entries
                    (id, tenant_id, balance_id, entry_type, delta_minutes, before_used_minutes,
                     after_used_minutes, reason, actor_user_id, device_id, session_id, request_id)
                VALUES (?, ?, ?, 'ADJUST', ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), actor.tenantId(), balanceId, allocatedMinutes - before, before,
                allocatedMinutes, required(reason, "调整原因", 500), actor.userId(), actor.deviceId(),
                actor.sessionId(), requestId);
        audit(actor, "ATTENDANCE_LEAVE_BALANCE_SET", "ATTENDANCE_LEAVE_BALANCE", balanceId, requestId);
        return balance(actor, userId, leaveTypeId, year);
    }

    public List<LeaveBalance> balances(AuthPrincipal actor, UUID requestedUserId, int year) {
        UUID userId = requestedUserId == null ? actor.userId() : requestedUserId;
        if (!actor.isTenantAdmin() && !actor.userId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "普通成员只能查看本人假期余额");
        }
        requireUser(actor.tenantId(), userId);
        return jdbc.query("""
                SELECT t.id leave_type_id, t.code, t.name, t.allow_overdraft, t.minimum_unit_minutes,
                       COALESCE(b.allocated_minutes, t.annual_allowance_minutes) allocated_minutes,
                       COALESCE(b.used_minutes, 0) used_minutes
                FROM attendance_leave_types t LEFT JOIN attendance_leave_balances b
                  ON b.tenant_id = t.tenant_id AND b.leave_type_id = t.id AND b.user_id = ? AND b.balance_year = ?
                WHERE t.tenant_id = ? AND t.status = 'ACTIVE' ORDER BY t.name, t.id
                """, (rs, row) -> new LeaveBalance(userId, rs.getObject("leave_type_id", UUID.class),
                rs.getString("code"), rs.getString("name"), year, rs.getInt("allocated_minutes"),
                rs.getInt("used_minutes"), rs.getInt("allocated_minutes") - rs.getInt("used_minutes"),
                rs.getBoolean("allow_overdraft"), rs.getInt("minimum_unit_minutes")), userId, year, actor.tenantId());
    }

    @Transactional
    public LeaveRequest applyLeave(AuthPrincipal actor, UUID leaveTypeId, LocalDate startDate, LocalDate endDate,
            String durationUnit, Integer requestedMinutes, String reason, UUID definitionId, String requestId) {
        if (startDate == null || endDate == null || endDate.isBefore(startDate)
                || ChronoUnit.DAYS.between(startDate, endDate) > 30) {
            throw badRequest("请假日期无效或跨度超过 31 天");
        }
        String unit = required(durationUnit, "请假单位", 20).toUpperCase();
        if (!Set.of("DAY", "HALF_DAY", "HOUR").contains(unit)) throw badRequest("请假单位无效");
        if (!"DAY".equals(unit) && !startDate.equals(endDate)) throw badRequest("半天或小时请假必须是同一天");
        LeaveType type = leaveType(actor, leaveTypeId);
        if (!"ACTIVE".equals(type.status())) throw new ResponseStatusException(HttpStatus.CONFLICT, "假期类型已停用");
        int minutes = calculateLeaveMinutes(actor, startDate, endDate, unit, requestedMinutes);
        if (minutes <= 0 || minutes % type.minimumUnitMinutes() != 0) {
            throw badRequest("请假时长不符合假期最小单位");
        }
        UUID id = UUID.randomUUID();
        String cleanReason = required(reason, "请假事由", 1000);
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("leaveType", type.name());
        form.put("startDate", startDate.toString());
        form.put("endDate", endDate.toString());
        form.put("duration", java.math.BigDecimal.valueOf(minutes).divide(java.math.BigDecimal.valueOf(480), 3,
                java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString());
        form.put("reason", cleanReason);
        UUID approvalId = approvals.submit(actor, definitionId, "LEAVE", "请假申请：" + type.name(), form, requestId);
        jdbc.update("""
                INSERT INTO attendance_leave_requests
                    (id, tenant_id, user_id, leave_type_id, start_date, end_date, duration_unit,
                     requested_minutes, reason, approval_definition_id, approval_instance_id,
                     device_id, session_id, request_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, actor.tenantId(), actor.userId(), leaveTypeId, Date.valueOf(startDate), Date.valueOf(endDate),
                unit, minutes, cleanReason, definitionId, approvalId, actor.deviceId(), actor.sessionId(), requestId);
        audit(actor, "ATTENDANCE_LEAVE_REQUESTED", "ATTENDANCE_LEAVE_REQUEST", id, requestId);
        return leaveRequest(actor, id);
    }

    public List<LeaveRequest> leaveRequests(AuthPrincipal actor, UUID requestedUserId) {
        UUID userId = requestedUserId == null ? actor.userId() : requestedUserId;
        if (!actor.isTenantAdmin() && !actor.userId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "普通成员只能查看本人请假申请");
        }
        requireUser(actor.tenantId(), userId);
        return queryLeaveRequests(actor.tenantId(), "r.user_id = ?", userId);
    }

    @Transactional
    public LeaveRequest cancelApprovedLeave(AuthPrincipal actor, UUID requestIdValue, String reason,
            String confirmation, String requestId) {
        if (!"CANCEL_APPROVED_LEAVE".equals(confirmation)) throw badRequest("确认词必须为 CANCEL_APPROVED_LEAVE");
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM attendance_leave_requests "
                + "WHERE id = ? AND tenant_id = ? AND user_id = ? FOR UPDATE", requestIdValue,
                actor.tenantId(), actor.userId());
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "请假申请不存在");
        Map<String, Object> row = rows.getFirst();
        if (!"APPROVED".equals(row.get("status"))) throw new ResponseStatusException(HttpStatus.CONFLICT, "只有已通过请假可以销假");
        restoreBalance(actor, row, required(reason, "销假原因", 500), requestId);
        jdbc.update("UPDATE attendance_leave_requests SET status = 'CANCELLED', cancelled_at = CURRENT_TIMESTAMP "
                + "WHERE id = ?", requestIdValue);
        audit(actor, "ATTENDANCE_LEAVE_CANCELLED", "ATTENDANCE_LEAVE_REQUEST", requestIdValue, requestId);
        return leaveRequest(actor, requestIdValue);
    }

    public RequestPolicy requestPolicy(AuthPrincipal actor) {
        return jdbc.query("SELECT correction_window_days, monthly_correction_limit FROM attendance_request_policies "
                + "WHERE tenant_id = ?", (rs, row) -> new RequestPolicy(rs.getInt(1), rs.getInt(2)), actor.tenantId())
                .stream().findFirst().orElse(new RequestPolicy(30, 3));
    }

    @Transactional
    public RequestPolicy updateRequestPolicy(AuthPrincipal actor, int windowDays, int monthlyLimit, String requestId) {
        requireAdmin(actor);
        jdbc.update("""
                INSERT INTO attendance_request_policies
                    (tenant_id, correction_window_days, monthly_correction_limit, updated_by)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (tenant_id) DO UPDATE SET correction_window_days = EXCLUDED.correction_window_days,
                    monthly_correction_limit = EXCLUDED.monthly_correction_limit, updated_by = EXCLUDED.updated_by,
                    updated_at = CURRENT_TIMESTAMP
                """, actor.tenantId(), windowDays, monthlyLimit, actor.userId());
        audit(actor, "ATTENDANCE_REQUEST_POLICY_UPDATED", "TENANT", actor.tenantId(), requestId);
        return requestPolicy(actor);
    }

    @Transactional
    public CorrectionRequest applyCorrection(AuthPrincipal actor, LocalDate date, String requestType,
            String requestedStatus, String reason, UUID definitionId, String requestId) {
        RequestPolicy policy = requestPolicy(actor);
        if (date == null || date.isAfter(LocalDate.now()) || date.isBefore(LocalDate.now().minusDays(policy.windowDays()))) {
            throw badRequest("补卡或申诉日期超出允许范围");
        }
        String type = required(requestType, "申请类型", 20).toUpperCase();
        if (!Set.of("CLOCK_CORRECTION", "APPEAL").contains(type)) throw badRequest("申请类型无效");
        String target = required(requestedStatus, "目标状态", 40).toUpperCase();
        if (!TARGET_STATUSES.contains(target)) throw badRequest("目标状态无效");
        AttendanceService.DailyResult current = attendance.dailyResults(actor, date, date, null).getFirst();
        if (!CORRECTABLE.contains(current.statusCode())) throw new ResponseStatusException(HttpStatus.CONFLICT, "只有异常工作日可以补卡或申诉");
        Integer used = jdbc.queryForObject("SELECT COUNT(*) FROM attendance_correction_requests WHERE tenant_id = ? "
                + "AND user_id = ? AND request_type = 'CLOCK_CORRECTION' AND status IN ('PENDING','APPROVED') "
                + "AND work_date >= ? AND work_date < ?", Integer.class, actor.tenantId(), actor.userId(),
                Date.valueOf(date.withDayOfMonth(1)), Date.valueOf(date.withDayOfMonth(1).plusMonths(1)));
        if ("CLOCK_CORRECTION".equals(type) && used != null && used >= policy.monthlyLimit()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "本月补卡次数已用完");
        }
        String cleanReason = required(reason, "补卡或申诉原因", 1000);
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("clockDate", date.toString());
        form.put("shift", current.shiftName());
        form.put("clockType", target.contains("IN") ? "上班卡" : "下班卡");
        form.put("reason", cleanReason);
        UUID approvalId = approvals.submit(actor, definitionId, "CLOCK_CORRECTION", "考勤补卡/申诉：" + date,
                form, requestId);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO attendance_correction_requests
                        (id, tenant_id, user_id, work_date, request_type, original_status_code,
                         requested_status_code, reason, approval_definition_id, approval_instance_id,
                         device_id, session_id, request_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, id, actor.tenantId(), actor.userId(), Date.valueOf(date), type, current.statusCode(), target,
                    cleanReason, definitionId, approvalId, actor.deviceId(), actor.sessionId(), requestId);
        } catch (org.springframework.dao.DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该日期已有在途补卡或申诉");
        }
        audit(actor, "ATTENDANCE_CORRECTION_REQUESTED", "ATTENDANCE_CORRECTION_REQUEST", id, requestId);
        return correctionRequest(actor, id);
    }

    public List<CorrectionRequest> correctionRequests(AuthPrincipal actor, UUID requestedUserId) {
        UUID userId = requestedUserId == null ? actor.userId() : requestedUserId;
        if (!actor.isTenantAdmin() && !actor.userId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "普通成员只能查看本人补卡和申诉");
        }
        requireUser(actor.tenantId(), userId);
        return queryCorrectionRequests(actor.tenantId(), "r.user_id = ?", userId);
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onApprovalStatusChanged(ApprovalStatusChanged event) {
        applyLeaveApproval(event);
        applyCorrectionApproval(event);
    }

    private void applyLeaveApproval(ApprovalStatusChanged event) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM attendance_leave_requests WHERE tenant_id = ? "
                + "AND approval_instance_id = ? AND status = 'PENDING' FOR UPDATE", event.tenantId(), event.instanceId());
        if (rows.isEmpty()) return;
        Map<String, Object> row = rows.getFirst();
        if ("APPROVED".equals(event.status())) debitBalance(event, row);
        jdbc.update("UPDATE attendance_leave_requests SET status = ?, decided_at = CURRENT_TIMESTAMP WHERE id = ?",
                event.status(), row.get("id"));
    }

    private void debitBalance(ApprovalStatusChanged event, Map<String, Object> request) {
        int year = ((Date) request.get("start_date")).toLocalDate().getYear();
        UUID userId = (UUID) request.get("user_id");
        UUID typeId = (UUID) request.get("leave_type_id");
        UUID requestIdValue = (UUID) request.get("id");
        List<Map<String, Object>> existing = jdbc.queryForList("SELECT id FROM attendance_leave_balance_entries "
                + "WHERE tenant_id = ? AND leave_request_id = ? AND entry_type = 'DEBIT'", event.tenantId(), requestIdValue);
        if (!existing.isEmpty()) return;
        Map<String, Object> type = jdbc.queryForMap("SELECT annual_allowance_minutes, allow_overdraft FROM attendance_leave_types "
                + "WHERE id = ? AND tenant_id = ?", typeId, event.tenantId());
        UUID balanceId = jdbc.query("SELECT id FROM attendance_leave_balances WHERE tenant_id = ? AND user_id = ? "
                + "AND leave_type_id = ? AND balance_year = ? FOR UPDATE", (rs, row) -> rs.getObject(1, UUID.class),
                event.tenantId(), userId, typeId, year).stream().findFirst().orElse(null);
        if (balanceId == null) {
            balanceId = UUID.randomUUID();
            jdbc.update("INSERT INTO attendance_leave_balances (id, tenant_id, user_id, leave_type_id, balance_year, "
                    + "allocated_minutes) VALUES (?, ?, ?, ?, ?, ?)", balanceId, event.tenantId(), userId, typeId,
                    year, type.get("annual_allowance_minutes"));
        }
        Map<String, Object> balance = jdbc.queryForMap("SELECT allocated_minutes, used_minutes FROM attendance_leave_balances "
                + "WHERE id = ? FOR UPDATE", balanceId);
        int before = ((Number) balance.get("used_minutes")).intValue();
        int minutes = ((Number) request.get("requested_minutes")).intValue();
        int after = before + minutes;
        if (!Boolean.TRUE.equals(type.get("allow_overdraft"))
                && after > ((Number) balance.get("allocated_minutes")).intValue()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "假期余额不足，审批无法完成");
        }
        jdbc.update("UPDATE attendance_leave_balances SET used_minutes = ?, version = version + 1, "
                + "updated_at = CURRENT_TIMESTAMP WHERE id = ?", after, balanceId);
        jdbc.update("""
                INSERT INTO attendance_leave_balance_entries
                    (id, tenant_id, balance_id, leave_request_id, entry_type, delta_minutes,
                     before_used_minutes, after_used_minutes, reason, actor_user_id, device_id, session_id, request_id)
                VALUES (?, ?, ?, ?, 'DEBIT', ?, ?, ?, '请假审批通过', ?, ?, ?, ?)
                """, UUID.randomUUID(), event.tenantId(), balanceId, requestIdValue, minutes, before, after,
                event.actorUserId(), event.deviceId(), event.sessionId(), event.requestId());
    }

    private void applyCorrectionApproval(ApprovalStatusChanged event) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM attendance_correction_requests WHERE tenant_id = ? "
                + "AND approval_instance_id = ? AND status = 'PENDING' FOR UPDATE", event.tenantId(), event.instanceId());
        if (rows.isEmpty()) return;
        Map<String, Object> row = rows.getFirst();
        if ("APPROVED".equals(event.status())) {
            UUID correctionId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO attendance_result_corrections
                        (id, tenant_id, user_id, work_date, previous_status_code, corrected_status_code,
                         reason, created_by, device_id, session_id, request_id, source_approval_instance_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (tenant_id, source_approval_instance_id) WHERE source_approval_instance_id IS NOT NULL
                    DO NOTHING
                    """, correctionId, event.tenantId(), row.get("user_id"), row.get("work_date"),
                    row.get("original_status_code"), row.get("requested_status_code"),
                    "审批通过：" + row.get("reason"), event.actorUserId(), event.deviceId(), event.sessionId(),
                    event.requestId(), event.instanceId());
        }
        jdbc.update("UPDATE attendance_correction_requests SET status = ?, decided_at = CURRENT_TIMESTAMP WHERE id = ?",
                event.status(), row.get("id"));
    }

    private int calculateLeaveMinutes(AuthPrincipal actor, LocalDate from, LocalDate to, String unit,
            Integer requestedMinutes) {
        if ("HOUR".equals(unit)) {
            if (requestedMinutes == null || requestedMinutes <= 0) throw badRequest("小时请假必须填写分钟数");
            int dayMinutes = workMinutes(actor, from);
            if (dayMinutes <= 0 || requestedMinutes > dayMinutes) throw badRequest("小时请假超过当日应工作时长");
            return requestedMinutes;
        }
        int total = 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) total += workMinutes(actor, date);
        if ("HALF_DAY".equals(unit)) total /= 2;
        return total;
    }

    private int workMinutes(AuthPrincipal actor, LocalDate date) {
        AttendanceService.DailyResult result = attendance.dailyResults(actor, date, date, null).getFirst();
        if (result.shiftId() == null || "NON_WORKING".equals(result.statusCode())) return 0;
        Map<String, Object> shift = jdbc.queryForMap("SELECT shift_type, start_time, end_time, required_minutes, "
                + "break_minutes FROM attendance_shifts WHERE id = ? AND tenant_id = ?", result.shiftId(), actor.tenantId());
        if ("FLEXIBLE".equals(shift.get("shift_type"))) return ((Number) shift.get("required_minutes")).intValue();
        LocalTime start = ((Time) shift.get("start_time")).toLocalTime();
        LocalTime end = ((Time) shift.get("end_time")).toLocalTime();
        int minutes = (int) Duration.between(start, end).toMinutes();
        if (minutes <= 0) minutes += 1440;
        return minutes - ((Number) shift.get("break_minutes")).intValue();
    }

    private void restoreBalance(AuthPrincipal actor, Map<String, Object> request, String reason, String requestId) {
        UUID leaveRequestId = (UUID) request.get("id");
        List<Map<String, Object>> debits = jdbc.queryForList("""
                SELECT e.balance_id, e.delta_minutes, b.used_minutes
                FROM attendance_leave_balance_entries e JOIN attendance_leave_balances b ON b.id = e.balance_id
                WHERE e.tenant_id = ? AND e.leave_request_id = ? AND e.entry_type = 'DEBIT' FOR UPDATE OF b
                """, actor.tenantId(), leaveRequestId);
        if (debits.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "请假扣减流水不存在");
        Map<String, Object> debit = debits.getFirst();
        int before = ((Number) debit.get("used_minutes")).intValue();
        int minutes = ((Number) debit.get("delta_minutes")).intValue();
        int after = Math.max(0, before - minutes);
        jdbc.update("UPDATE attendance_leave_balances SET used_minutes = ?, version = version + 1, "
                + "updated_at = CURRENT_TIMESTAMP WHERE id = ?", after, debit.get("balance_id"));
        jdbc.update("""
                INSERT INTO attendance_leave_balance_entries
                    (id, tenant_id, balance_id, leave_request_id, entry_type, delta_minutes,
                     before_used_minutes, after_used_minutes, reason, actor_user_id, device_id, session_id, request_id)
                VALUES (?, ?, ?, ?, 'RESTORE', ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), actor.tenantId(), debit.get("balance_id"), leaveRequestId, -minutes,
                before, after, reason, actor.userId(), actor.deviceId(), actor.sessionId(), requestId);
    }

    private LeaveType leaveType(AuthPrincipal actor, UUID id) {
        return leaveTypes(actor).stream().filter(type -> type.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "假期类型不存在"));
    }

    private LeaveBalance balance(AuthPrincipal actor, UUID userId, UUID typeId, int year) {
        return balances(actor, userId, year).stream().filter(item -> item.leaveTypeId().equals(typeId)).findFirst()
                .orElseThrow();
    }

    private LeaveRequest leaveRequest(AuthPrincipal actor, UUID id) {
        return queryLeaveRequests(actor.tenantId(), "r.id = ?", id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "请假申请不存在"));
    }

    private List<LeaveRequest> queryLeaveRequests(UUID tenantId, String predicate, Object value) {
        return jdbc.query("""
                SELECT r.id, r.user_id, u.display_name, r.leave_type_id, t.name leave_type_name,
                       r.start_date, r.end_date, r.duration_unit, r.requested_minutes, r.reason,
                       r.approval_instance_id, r.status, r.applied_at, r.decided_at, r.cancelled_at
                FROM attendance_leave_requests r JOIN identity_user_projection u ON u.id = r.user_id AND u.tenant_id = r.tenant_id
                JOIN attendance_leave_types t ON t.id = r.leave_type_id AND t.tenant_id = r.tenant_id
                WHERE r.tenant_id = ? AND %s ORDER BY r.applied_at DESC, r.id
                """.formatted(predicate), (rs, row) -> new LeaveRequest(rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getString("display_name"),
                rs.getObject("leave_type_id", UUID.class), rs.getString("leave_type_name"),
                rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate(),
                rs.getString("duration_unit"), rs.getInt("requested_minutes"), rs.getString("reason"),
                rs.getObject("approval_instance_id", UUID.class), rs.getString("status"),
                instant(rs.getTimestamp("applied_at")), instant(rs.getTimestamp("decided_at")),
                instant(rs.getTimestamp("cancelled_at"))), tenantId, value);
    }

    private CorrectionRequest correctionRequest(AuthPrincipal actor, UUID id) {
        return queryCorrectionRequests(actor.tenantId(), "r.id = ?", id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "补卡或申诉不存在"));
    }

    private List<CorrectionRequest> queryCorrectionRequests(UUID tenantId, String predicate, Object value) {
        return jdbc.query("""
                SELECT r.id, r.user_id, u.display_name, r.work_date, r.request_type, r.original_status_code,
                       r.requested_status_code, r.reason, r.approval_instance_id, r.status, r.applied_at, r.decided_at
                FROM attendance_correction_requests r JOIN identity_user_projection u ON u.id = r.user_id AND u.tenant_id = r.tenant_id
                WHERE r.tenant_id = ? AND %s ORDER BY r.applied_at DESC, r.id
                """.formatted(predicate), (rs, row) -> new CorrectionRequest(rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getString("display_name"),
                rs.getDate("work_date").toLocalDate(), rs.getString("request_type"),
                rs.getString("original_status_code"), rs.getString("requested_status_code"), rs.getString("reason"),
                rs.getObject("approval_instance_id", UUID.class), rs.getString("status"),
                instant(rs.getTimestamp("applied_at")), instant(rs.getTimestamp("decided_at"))), tenantId, value);
    }

    private void requireUser(UUID tenantId, UUID userId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM identity_user_projection WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE'",
                Integer.class, tenantId, userId);
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "成员不存在");
    }

    private void requireAdmin(AuthPrincipal actor) {
        if (!actor.isTenantAdmin()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅企业管理员可操作");
    }

    private String required(String value, String label, int max) {
        if (value == null || value.isBlank()) throw badRequest(label + "不能为空");
        String clean = value.trim();
        if (clean.length() > max) throw badRequest(label + "过长");
        return clean;
    }

    private void audit(AuthPrincipal actor, String event, String targetType, UUID targetId, String requestId) {
        auditLog.append(actor, event, targetType, targetId, requestId);
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private Instant instant(Timestamp value) { return value == null ? null : value.toInstant(); }

    
    
    
    
    
}
