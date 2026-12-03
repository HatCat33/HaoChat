package com.haochat.attendance;

import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.audit.AuditLogPort;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Stable application port; database implementation lives in the module infrastructure package. */
public abstract class AttendanceService {
    public abstract Shift createShift(AuthPrincipal actor, String name, LocalTime startTime, LocalTime endTime,
                int breakMinutes, String requestId);

    public abstract Shift createShift(AuthPrincipal actor, String name, String shiftType, LocalTime startTime,
                LocalTime endTime, LocalTime latestStartTime, Integer requiredMinutes, int breakMinutes,
                String requestId);

    public abstract List<Shift> shifts(AuthPrincipal actor);

    public abstract Group createFixedGroup(AuthPrincipal actor, String name, UUID shiftId, LocalDate effectiveFrom,
                List<UUID> requestedUserIds, String requestId);

    public abstract Group createGroup(AuthPrincipal actor, String name, String groupType, UUID shiftId,
                LocalDate effectiveFrom, List<UUID> requestedUserIds, String requestId);

    public abstract ScheduleDay createScheduleDay(AuthPrincipal actor, UUID groupId, LocalDate date, UUID shiftId,
                String requestId);

    public abstract List<ScheduleDay> scheduleDays(AuthPrincipal actor, UUID groupId, LocalDate from, LocalDate to);

    public abstract List<Group> groups(AuthPrincipal actor);

    public abstract CalendarDay createCalendarDay(AuthPrincipal actor, LocalDate date, String dayType, String name,
                String requestId);

    public abstract List<CalendarDay> calendarDays(AuthPrincipal actor, LocalDate from, LocalDate to);

    public abstract Today today(AuthPrincipal actor);

    public abstract Today clock(AuthPrincipal actor, String clockType, String method, String wifiIdentifier,
                BigDecimal latitude, BigDecimal longitude, String locationLabel, String note,
                boolean privacyAcknowledged, String requestId);

    public abstract List<ClockRecord> clockRecords(AuthPrincipal actor, LocalDate date);

    public abstract List<DailyResult> dailyResults(AuthPrincipal actor, LocalDate from, LocalDate to, UUID requestedUserId);

    public abstract List<ResultSummary> resultSummary(AuthPrincipal actor, LocalDate from, LocalDate to,
                UUID requestedUserId);

    public abstract DailyResult correctResult(AuthPrincipal actor, UUID userId, LocalDate date, String statusCode,
                String reason, String requestId);

    public abstract List<ResultCorrection> resultCorrections(AuthPrincipal actor, UUID requestedUserId, LocalDate date);

    public record Shift(UUID id, String name, String shiftType, LocalTime startTime, LocalTime endTime,
                LocalTime latestStartTime, Integer requiredMinutes, int breakMinutes, String status,
                Instant createdAt) { }

    public record Member(UUID userId, String displayName, LocalDate effectiveFrom, LocalDate effectiveTo) { }

    public record Group(UUID id, String name, String groupType, UUID shiftId, String shiftName, LocalTime startTime,
                LocalTime endTime, LocalTime latestStartTime, Integer requiredMinutes, int breakMinutes,
                LocalDate effectiveFrom, String status, List<Member> members) { }

    public record Assignment(UUID groupId, String groupName, String groupType, UUID shiftId, String shiftName,
                String shiftType, LocalTime startTime, LocalTime endTime, LocalTime latestStartTime,
                Integer requiredMinutes, int breakMinutes) { }

    public record ScheduleDay(UUID id, UUID groupId, LocalDate date, UUID shiftId, String shiftName,
                LocalTime startTime, LocalTime endTime, Instant createdAt) { }

    public record ResultClock(UUID id, String clockType, Instant clockedAt) { }

    public record DailyResult(UUID userId, String username, String displayName, LocalDate date,
                CalendarDay calendarDay, UUID groupId, String groupName, String groupType, UUID shiftId,
                String shiftName, String statusCode, String statusDescription, List<ResultClock> clocks,
                List<ResultCorrection> corrections) { }

    public record ResultCorrection(UUID id, UUID userId, LocalDate date, String previousStatusCode,
                String correctedStatusCode, String reason, UUID createdBy, String createdByName,
                Instant createdAt) { }

    public record ResultSummary(UUID userId, String username, String displayName, LocalDate from, LocalDate to,
                int totalDays, long workingDays, long normalDays, long abnormalDays, long leaveDays, long nonWorkingDays,
                long unassignedDays, long correctedDays, java.util.Map<String, Long> statusCounts) { }

    public record ClockRecord(UUID id, UUID userId, String username, String displayName, LocalDate workDate,
                String clockType, String method, String wifiIdentifier, BigDecimal latitude, BigDecimal longitude,
                String locationLabel, String note,
                boolean privacyAcknowledged, Instant clockedAt) { }

    public record CalendarDay(UUID id, LocalDate date, String dayType, String name, String source,
                boolean nonWorking, Instant createdAt) { }

    public record Today(LocalDate date, CalendarDay calendarDay, Assignment assignment, String assignmentReason,
                List<ClockRecord> records) { }
}
