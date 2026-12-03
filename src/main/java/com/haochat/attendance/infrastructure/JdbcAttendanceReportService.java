package com.haochat.attendance.infrastructure;



import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import com.haochat.attendance.AttendanceReportService;
import com.haochat.attendance.AttendanceService;
import com.haochat.identity.AuthPrincipal;
import com.haochat.organization.OrganizationAuthorizer;
import com.haochat.organization.OrganizationReportingScope;
import com.haochat.shared.audit.AuditLogPort;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JdbcAttendanceReportService extends AttendanceReportService {
    private final JdbcTemplate jdbc;
    private final AttendanceService attendance;
    private final OrganizationAuthorizer authorizer;
    private final AuditLogPort auditLog;
    private final OrganizationReportingScope organizationScope;

    public JdbcAttendanceReportService(JdbcTemplate jdbc, AttendanceService attendance,
            OrganizationAuthorizer authorizer, AuditLogPort auditLog,
            OrganizationReportingScope organizationScope) {
        this.jdbc = jdbc;
        this.attendance = attendance;
        this.authorizer = authorizer;
        this.auditLog = auditLog;
        this.organizationScope = organizationScope;
    }

    @Autowired
    public JdbcAttendanceReportService(AttendancePersistence persistence, AttendanceService attendance,
            OrganizationAuthorizer authorizer, AuditLogPort auditLog,
            OrganizationReportingScope organizationScope) {
        this(persistence.jdbc(), attendance, authorizer, auditLog, organizationScope);
    }

    public Report report(AuthPrincipal actor, String scopeType, UUID scopeId, LocalDate from, LocalDate to) {
        validateRange(from, to);
        String scope = scopeType == null ? "PERSONAL" : scopeType.trim().toUpperCase();
        List<UUID> users = visibleUsers(actor, scope, scopeId, false);
        List<AttendanceService.DailyResult> days = new ArrayList<>();
        for (UUID userId : users) days.addAll(attendance.dailyResults(adminView(actor), from, to, userId));
        List<AttendanceService.ResultSummary> summaries = new ArrayList<>();
        for (UUID userId : users) summaries.addAll(attendance.resultSummary(adminView(actor), from, to, userId));
        long total = summaries.stream().mapToLong(AttendanceService.ResultSummary::totalDays).sum();
        long working = summaries.stream().mapToLong(AttendanceService.ResultSummary::workingDays).sum();
        long normal = summaries.stream().mapToLong(AttendanceService.ResultSummary::normalDays).sum();
        long abnormal = summaries.stream().mapToLong(AttendanceService.ResultSummary::abnormalDays).sum();
        long leave = summaries.stream().mapToLong(AttendanceService.ResultSummary::leaveDays).sum();
        long corrected = summaries.stream().mapToLong(AttendanceService.ResultSummary::correctedDays).sum();
        long unassigned = summaries.stream().mapToLong(AttendanceService.ResultSummary::unassignedDays).sum();
        return new Report(scope, scopeId, from, to, users.size(), total, working, normal, abnormal, leave, corrected,
                unassigned, summaries, days);
    }

    public Export export(AuthPrincipal actor, String scopeType, UUID scopeId, LocalDate from, LocalDate to,
            String reason, String confirmation, String requestId) {
        if (!"EXPORT_ATTENDANCE_REPORT".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "确认词必须为 EXPORT_ATTENDANCE_REPORT");
        }
        String cleanReason = required(reason, "导出原因", 500);
        String scope = scopeType == null ? "PERSONAL" : scopeType.trim().toUpperCase();
        visibleUsers(actor, scope, scopeId, true);
        Report report = report(actor, scope, scopeId, from, to);
        UUID exportId = UUID.randomUUID();
        String fileName = "HaoChat-考勤报表-" + from + "-" + to + "-" + exportId.toString().substring(0, 8) + ".xlsx";
        byte[] content = workbook(report);
        jdbc.update("""
                INSERT INTO attendance_report_exports
                    (id, tenant_id, actor_user_id, scope_type, scope_id, date_from, date_to, format,
                     row_count, file_name, reason, device_id, session_id, request_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'XLSX', ?, ?, ?, ?, ?, ?)
                """, exportId, actor.tenantId(), actor.userId(), scope, scopeId, Date.valueOf(from), Date.valueOf(to),
                report.days().size(), fileName, cleanReason, actor.deviceId(), actor.sessionId(), requestId);
        audit(actor, "ATTENDANCE_REPORT_EXPORTED", exportId, requestId);
        return new Export(exportId, fileName, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                content, report.days().size(), Instant.now());
    }

    private List<UUID> visibleUsers(AuthPrincipal actor, String scope, UUID scopeId, boolean export) {
        return switch (scope) {
            case "PERSONAL" -> {
                UUID userId = scopeId == null ? actor.userId() : scopeId;
                if (!actor.userId().equals(userId) && !actor.isTenantAdmin()) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN, "普通成员只能查看本人考勤报表");
                }
                requireUser(actor.tenantId(), userId);
                yield List.of(userId);
            }
            case "ENTERPRISE" -> {
                if (!actor.isTenantAdmin()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅企业管理员可查看企业报表");
                yield organizationScope.activeUserIds(actor.tenantId());
            }
            case "DEPARTMENT" -> {
                requireDepartment(actor.tenantId(), scopeId);
                authorizer.require(actor, export ? "attendance.report.export" : "attendance.report.read", scopeId);
                yield organizationScope.activeUserIdsIncludingDepartmentDescendants(actor.tenantId(), scopeId);
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "报表范围无效");
        };
    }

    private byte[] workbook(Report report) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("考勤明细");
            CellStyle header = workbook.createCellStyle();
            header.setFillForegroundColor(IndexedColors.LIGHT_BLUE.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            String[] headings = {"日期", "姓名", "账号", "状态", "说明", "班次", "原始打卡数", "纠正次数"};
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headings.length; i++) { headerRow.createCell(i).setCellValue(headings[i]); headerRow.getCell(i).setCellStyle(header); }
            int rowNumber = 1;
            for (AttendanceService.DailyResult day : report.days()) {
                Row row = sheet.createRow(rowNumber++);
                row.createCell(0).setCellValue(day.date().toString()); row.createCell(1).setCellValue(day.displayName());
                row.createCell(2).setCellValue(day.username()); row.createCell(3).setCellValue(day.statusCode());
                row.createCell(4).setCellValue(day.statusDescription()); row.createCell(5).setCellValue(day.shiftName() == null ? "" : day.shiftName());
                row.createCell(6).setCellValue(day.clocks().size()); row.createCell(7).setCellValue(day.corrections().size());
            }
            sheet.createFreezePane(0, 1); sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, headings.length - 1));
            int[] widths = {14, 18, 18, 20, 28, 20, 14, 14};
            for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256);
            Sheet summary = workbook.createSheet("汇总");
            String[][] values = {{"范围", report.scopeType()}, {"开始日期", report.from().toString()},
                    {"结束日期", report.to().toString()}, {"成员数", String.valueOf(report.memberCount())},
                    {"应考勤天数", String.valueOf(report.workingDays())}, {"正常天数", String.valueOf(report.normalDays())},
                    {"异常天数", String.valueOf(report.abnormalDays())}, {"请假天数", String.valueOf(report.leaveDays())},
                    {"已纠正天数", String.valueOf(report.correctedDays())}};
            for (int i = 0; i < values.length; i++) { Row row = summary.createRow(i); row.createCell(0).setCellValue(values[i][0]); row.createCell(1).setCellValue(values[i][1]); }
            summary.setColumnWidth(0, 18 * 256); summary.setColumnWidth(1, 22 * 256);
            workbook.write(output); return output.toByteArray();
        } catch (IOException exception) { throw new IllegalStateException("Excel 报表生成失败", exception); }
    }

    private AuthPrincipal adminView(AuthPrincipal actor) {
        return actor.isTenantAdmin() ? actor : new AuthPrincipal(actor.tenantId(), actor.userId(), actor.username(),
                actor.displayName(), "TENANT_ADMIN", actor.deviceId(), actor.sessionId());
    }
    private void validateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 30)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "报表日期无效或跨度超过 31 天");
    }
    private void requireDepartment(UUID tenantId, UUID id) { if (!organizationScope.activeDepartmentExists(tenantId, id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "部门不存在"); }
    private void requireUser(UUID tenantId, UUID id) { if (!organizationScope.activeUserExists(tenantId, id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "成员不存在"); }
    private String required(String value, String label, int max) { if (value == null || value.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + "不能为空"); String clean = value.trim(); if (clean.length() > max) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + "过长"); return clean; }
    private void audit(AuthPrincipal actor, String event, UUID targetId, String requestId) { auditLog.append(actor, event, "ATTENDANCE_EXPORT", targetId, requestId); }

    
    
}
