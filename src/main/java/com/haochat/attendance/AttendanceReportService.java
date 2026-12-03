package com.haochat.attendance;

import com.haochat.attendance.AttendanceService;
import com.haochat.identity.AuthPrincipal;
import com.haochat.organization.OrganizationAuthorizer;
import com.haochat.organization.OrganizationReportingScope;
import com.haochat.shared.audit.AuditLogPort;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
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
import org.springframework.web.server.ResponseStatusException;

/** Stable application port; database implementation lives in the module infrastructure package. */
public abstract class AttendanceReportService {
    public abstract Report report(AuthPrincipal actor, String scopeType, UUID scopeId, LocalDate from, LocalDate to);

    public abstract Export export(AuthPrincipal actor, String scopeType, UUID scopeId, LocalDate from, LocalDate to,
                String reason, String confirmation, String requestId);

    public record Report(String scopeType, UUID scopeId, LocalDate from, LocalDate to, int memberCount,
                long totalDays, long workingDays, long normalDays, long abnormalDays, long leaveDays,
                long correctedDays, long unassignedDays, List<AttendanceService.ResultSummary> members,
                List<AttendanceService.DailyResult> days) { }

    public record Export(UUID id, String fileName, String mediaType, byte[] content, int rowCount, Instant createdAt) { }
}
