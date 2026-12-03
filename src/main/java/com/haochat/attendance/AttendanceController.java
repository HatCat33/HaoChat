package com.haochat.attendance;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import java.nio.charset.StandardCharsets;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/attendance")
public class AttendanceController {

    private final AttendanceService service;
    private final AttendanceWorkflowService workflows;
    private final AttendanceReportService reports;

    public AttendanceController(AttendanceService service, AttendanceWorkflowService workflows,
            AttendanceReportService reports) {
        this.service = service;
        this.workflows = workflows;
        this.reports = reports;
    }

    @GetMapping("/shifts")
    List<AttendanceService.Shift> shifts(HttpServletRequest request) { return service.shifts(principal(request)); }

    @PostMapping("/shifts")
    @ResponseStatus(HttpStatus.CREATED)
    AttendanceService.Shift createShift(@Valid @RequestBody ShiftRequest body, HttpServletRequest request) {
        return service.createShift(principal(request), body.name(), body.shiftType(), body.startTime(), body.endTime(),
                body.latestStartTime(), body.requiredMinutes(), body.breakMinutes(), requestId(request));
    }

    @GetMapping("/groups")
    List<AttendanceService.Group> groups(HttpServletRequest request) { return service.groups(principal(request)); }

    @GetMapping("/calendar-days")
    List<AttendanceService.CalendarDay> calendarDays(@RequestParam @NotNull LocalDate from,
            @RequestParam @NotNull LocalDate to, HttpServletRequest request) {
        return service.calendarDays(principal(request), from, to);
    }

    @PostMapping("/calendar-days")
    @ResponseStatus(HttpStatus.CREATED)
    AttendanceService.CalendarDay createCalendarDay(@Valid @RequestBody CalendarDayRequest body,
            HttpServletRequest request) {
        return service.createCalendarDay(principal(request), body.date(), body.dayType(), body.name(),
                requestId(request));
    }

    @PostMapping("/groups")
    @ResponseStatus(HttpStatus.CREATED)
    AttendanceService.Group createGroup(@Valid @RequestBody GroupRequest body, HttpServletRequest request) {
        return service.createGroup(principal(request), body.name(), body.groupType(), body.shiftId(), body.effectiveFrom(),
                body.userIds(), requestId(request));
    }

    @GetMapping("/groups/{groupId}/schedules")
    List<AttendanceService.ScheduleDay> schedules(@PathVariable UUID groupId,
            @RequestParam @NotNull LocalDate from, @RequestParam @NotNull LocalDate to,
            HttpServletRequest request) {
        return service.scheduleDays(principal(request), groupId, from, to);
    }

    @PostMapping("/groups/{groupId}/schedules")
    @ResponseStatus(HttpStatus.CREATED)
    AttendanceService.ScheduleDay createSchedule(@PathVariable UUID groupId,
            @Valid @RequestBody ScheduleRequest body, HttpServletRequest request) {
        return service.createScheduleDay(principal(request), groupId, body.date(), body.shiftId(), requestId(request));
    }

    @GetMapping("/today")
    AttendanceService.Today today(HttpServletRequest request) { return service.today(principal(request)); }

    @PostMapping("/clock-records")
    @ResponseStatus(HttpStatus.CREATED)
    AttendanceService.Today clock(@Valid @RequestBody ClockRequest body, HttpServletRequest request) {
        return service.clock(principal(request), body.clockType(), body.method(), body.wifiIdentifier(),
                body.latitude(), body.longitude(), body.locationLabel(), body.note(), body.privacyAcknowledged(),
                requestId(request));
    }

    @GetMapping("/clock-records")
    List<AttendanceService.ClockRecord> records(@RequestParam @NotNull LocalDate date, HttpServletRequest request) {
        return service.clockRecords(principal(request), date);
    }

    @GetMapping("/results")
    List<AttendanceService.DailyResult> results(@RequestParam @NotNull LocalDate from,
            @RequestParam @NotNull LocalDate to, @RequestParam(required = false) UUID userId,
            HttpServletRequest request) {
        return service.dailyResults(principal(request), from, to, userId);
    }

    @GetMapping("/summary")
    List<AttendanceService.ResultSummary> summary(@RequestParam @NotNull LocalDate from,
            @RequestParam @NotNull LocalDate to, @RequestParam(required = false) UUID userId,
            HttpServletRequest request) {
        return service.resultSummary(principal(request), from, to, userId);
    }

    @GetMapping("/result-corrections")
    List<AttendanceService.ResultCorrection> resultCorrections(@RequestParam @NotNull UUID userId,
            @RequestParam @NotNull LocalDate date, HttpServletRequest request) {
        return service.resultCorrections(principal(request), userId, date);
    }

    @PostMapping("/result-corrections")
    @ResponseStatus(HttpStatus.CREATED)
    AttendanceService.DailyResult correctResult(@Valid @RequestBody ResultCorrectionRequest body,
            HttpServletRequest request) {
        return service.correctResult(principal(request), body.userId(), body.date(), body.statusCode(),
                body.reason(), requestId(request));
    }

    @GetMapping("/leave-types")
    List<AttendanceWorkflowService.LeaveType> leaveTypes(HttpServletRequest request) {
        return workflows.leaveTypes(principal(request));
    }

    @PostMapping("/leave-types")
    @ResponseStatus(HttpStatus.CREATED)
    AttendanceWorkflowService.LeaveType createLeaveType(@Valid @RequestBody LeaveTypeRequest body,
            HttpServletRequest request) {
        return workflows.createLeaveType(principal(request), body.code(), body.name(), body.annualAllowanceMinutes(),
                body.allowOverdraft(), body.minimumUnitMinutes(), body.proofRequired(), requestId(request));
    }

    @GetMapping("/leave-balances")
    List<AttendanceWorkflowService.LeaveBalance> leaveBalances(@RequestParam(required = false) UUID userId,
            @RequestParam @Min(2000) @Max(2200) int year, HttpServletRequest request) {
        return workflows.balances(principal(request), userId, year);
    }

    @PostMapping("/leave-balances")
    AttendanceWorkflowService.LeaveBalance setLeaveBalance(@Valid @RequestBody LeaveBalanceRequest body,
            HttpServletRequest request) {
        return workflows.setBalance(principal(request), body.userId(), body.leaveTypeId(), body.year(),
                body.allocatedMinutes(), body.reason(), requestId(request));
    }

    @GetMapping("/leave-requests")
    List<AttendanceWorkflowService.LeaveRequest> leaveRequests(@RequestParam(required = false) UUID userId,
            HttpServletRequest request) {
        return workflows.leaveRequests(principal(request), userId);
    }

    @PostMapping("/leave-requests")
    @ResponseStatus(HttpStatus.CREATED)
    AttendanceWorkflowService.LeaveRequest applyLeave(@Valid @RequestBody LeaveRequest body,
            HttpServletRequest request) {
        return workflows.applyLeave(principal(request), body.leaveTypeId(), body.startDate(), body.endDate(),
                body.durationUnit(), body.requestedMinutes(), body.reason(), body.approvalDefinitionId(),
                requestId(request));
    }

    @PostMapping("/leave-requests/{leaveRequestId}/cancel")
    AttendanceWorkflowService.LeaveRequest cancelLeave(@PathVariable UUID leaveRequestId,
            @Valid @RequestBody LeaveCancelRequest body, HttpServletRequest request) {
        return workflows.cancelApprovedLeave(principal(request), leaveRequestId, body.reason(), body.confirmation(),
                requestId(request));
    }

    @GetMapping("/request-policy")
    AttendanceWorkflowService.RequestPolicy requestPolicy(HttpServletRequest request) {
        return workflows.requestPolicy(principal(request));
    }

    @PostMapping("/request-policy")
    AttendanceWorkflowService.RequestPolicy updateRequestPolicy(@Valid @RequestBody RequestPolicyRequest body,
            HttpServletRequest request) {
        return workflows.updateRequestPolicy(principal(request), body.windowDays(), body.monthlyLimit(),
                requestId(request));
    }

    @GetMapping("/correction-requests")
    List<AttendanceWorkflowService.CorrectionRequest> correctionRequests(
            @RequestParam(required = false) UUID userId, HttpServletRequest request) {
        return workflows.correctionRequests(principal(request), userId);
    }

    @PostMapping("/correction-requests")
    @ResponseStatus(HttpStatus.CREATED)
    AttendanceWorkflowService.CorrectionRequest applyCorrection(@Valid @RequestBody CorrectionRequest body,
            HttpServletRequest request) {
        return workflows.applyCorrection(principal(request), body.date(), body.requestType(), body.requestedStatusCode(),
                body.reason(), body.approvalDefinitionId(), requestId(request));
    }

    @GetMapping("/reports")
    AttendanceReportService.Report report(@RequestParam String scopeType,
            @RequestParam(required = false) UUID scopeId, @RequestParam @NotNull LocalDate from,
            @RequestParam @NotNull LocalDate to, HttpServletRequest request) {
        return reports.report(principal(request), scopeType, scopeId, from, to);
    }

    @PostMapping("/reports/export")
    ResponseEntity<byte[]> exportReport(@Valid @RequestBody ReportExportRequest body, HttpServletRequest request) {
        AttendanceReportService.Export export = reports.export(principal(request), body.scopeType(), body.scopeId(),
                body.from(), body.to(), body.reason(), body.confirmation(), requestId(request));
        String encoded = java.net.URLEncoder.encode(export.fileName(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .contentType(MediaType.parseMediaType(export.mediaType()))
                .header("X-HaoChat-Export-Id", export.id().toString())
                .body(export.content());
    }

    private AuthPrincipal principal(HttpServletRequest request) { return AuthContext.require(request); }
    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }

    public record ShiftRequest(@NotBlank @Size(max = 120) String name, String shiftType,
            @NotNull LocalTime startTime, LocalTime endTime, LocalTime latestStartTime,
            @Min(1) @Max(1440) Integer requiredMinutes, @Min(0) @Max(480) int breakMinutes) { }
    public record GroupRequest(@NotBlank @Size(max = 120) String name, String groupType, UUID shiftId,
            @NotNull LocalDate effectiveFrom, @NotEmpty @Size(max = 500) List<@NotNull UUID> userIds) { }
    public record ScheduleRequest(@NotNull LocalDate date, @NotNull UUID shiftId) { }
    public record CalendarDayRequest(@NotNull LocalDate date, @NotBlank String dayType,
            @NotBlank @Size(max = 120) String name) { }
    public record ClockRequest(@NotBlank String clockType, @NotBlank String method,
            @Size(max = 120) String wifiIdentifier, BigDecimal latitude, BigDecimal longitude,
            @Size(max = 200) String locationLabel, @Size(max = 500) String note,
            boolean privacyAcknowledged) { }
    public record ResultCorrectionRequest(@NotNull UUID userId, @NotNull LocalDate date,
            @NotBlank @Size(max = 40) String statusCode, @NotBlank @Size(max = 500) String reason) { }
    public record LeaveTypeRequest(@NotBlank @Size(max = 40) String code, @NotBlank @Size(max = 120) String name,
            @Min(0) @Max(1000000) int annualAllowanceMinutes, boolean allowOverdraft,
            @Min(1) @Max(1440) int minimumUnitMinutes, boolean proofRequired) { }
    public record LeaveBalanceRequest(@NotNull UUID userId, @NotNull UUID leaveTypeId,
            @Min(2000) @Max(2200) int year, @Min(0) @Max(1000000) int allocatedMinutes,
            @NotBlank @Size(max = 500) String reason) { }
    public record LeaveRequest(@NotNull UUID leaveTypeId, @NotNull LocalDate startDate, @NotNull LocalDate endDate,
            @NotBlank String durationUnit, @Min(1) Integer requestedMinutes,
            @NotBlank @Size(max = 1000) String reason, @NotNull UUID approvalDefinitionId) { }
    public record LeaveCancelRequest(@NotBlank @Size(max = 500) String reason,
            @NotBlank String confirmation) { }
    public record RequestPolicyRequest(@Min(1) @Max(180) int windowDays,
            @Min(0) @Max(100) int monthlyLimit) { }
    public record CorrectionRequest(@NotNull LocalDate date, @NotBlank String requestType,
            @NotBlank @Size(max = 40) String requestedStatusCode,
            @NotBlank @Size(max = 1000) String reason, @NotNull UUID approvalDefinitionId) { }
    public record ReportExportRequest(@NotBlank String scopeType, UUID scopeId,
            @NotNull LocalDate from, @NotNull LocalDate to, @NotBlank @Size(max = 500) String reason,
            @NotBlank String confirmation) { }
}
