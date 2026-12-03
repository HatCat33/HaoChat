package com.haochat.attendance;

import com.haochat.approval.api.ApprovalStatusChanged;
import com.haochat.approval.api.ApprovalWorkflowGateway;
import com.haochat.attendance.AttendanceService;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.audit.AuditLogPort;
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
import org.springframework.web.server.ResponseStatusException;

/** Stable application port; database implementation lives in the module infrastructure package. */
public abstract class AttendanceWorkflowService {
    public abstract LeaveType createLeaveType(AuthPrincipal actor, String code, String name, int allowanceMinutes,
                boolean allowOverdraft, int minimumUnitMinutes, boolean proofRequired, String requestId);

    public abstract List<LeaveType> leaveTypes(AuthPrincipal actor);

    public abstract LeaveBalance setBalance(AuthPrincipal actor, UUID userId, UUID leaveTypeId, int year,
                int allocatedMinutes, String reason, String requestId);

    public abstract List<LeaveBalance> balances(AuthPrincipal actor, UUID requestedUserId, int year);

    public abstract LeaveRequest applyLeave(AuthPrincipal actor, UUID leaveTypeId, LocalDate startDate, LocalDate endDate,
                String durationUnit, Integer requestedMinutes, String reason, UUID definitionId, String requestId);

    public abstract List<LeaveRequest> leaveRequests(AuthPrincipal actor, UUID requestedUserId);

    public abstract LeaveRequest cancelApprovedLeave(AuthPrincipal actor, UUID requestIdValue, String reason,
                String confirmation, String requestId);

    public abstract RequestPolicy requestPolicy(AuthPrincipal actor);

    public abstract RequestPolicy updateRequestPolicy(AuthPrincipal actor, int windowDays, int monthlyLimit, String requestId);

    public abstract CorrectionRequest applyCorrection(AuthPrincipal actor, LocalDate date, String requestType,
                String requestedStatus, String reason, UUID definitionId, String requestId);

    public abstract List<CorrectionRequest> correctionRequests(AuthPrincipal actor, UUID requestedUserId);

    public abstract void onApprovalStatusChanged(ApprovalStatusChanged event);

    public record LeaveType(UUID id, String code, String name, int annualAllowanceMinutes, boolean allowOverdraft,
                int minimumUnitMinutes, boolean proofRequired, String status, Instant createdAt) { }

    public record LeaveBalance(UUID userId, UUID leaveTypeId, String code, String name, int year,
                int allocatedMinutes, int usedMinutes, int remainingMinutes, boolean allowOverdraft,
                int minimumUnitMinutes) { }

    public record LeaveRequest(UUID id, UUID userId, String displayName, UUID leaveTypeId, String leaveTypeName,
                LocalDate startDate, LocalDate endDate, String durationUnit, int requestedMinutes, String reason,
                UUID approvalInstanceId, String status, Instant appliedAt, Instant decidedAt, Instant cancelledAt) { }

    public record RequestPolicy(int windowDays, int monthlyLimit) { }

    public record CorrectionRequest(UUID id, UUID userId, String displayName, LocalDate date, String requestType,
                String originalStatusCode, String requestedStatusCode, String reason, UUID approvalInstanceId,
                String status, Instant appliedAt, Instant decidedAt) { }
}
