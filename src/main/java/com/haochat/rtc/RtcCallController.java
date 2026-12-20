package com.haochat.rtc;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.rtc.api.RtcContracts.Call;
import com.haochat.rtc.api.RtcContracts.CallHistory;
import com.haochat.rtc.api.RtcContracts.MediaSession;
import com.haochat.rtc.api.RtcContracts.MediaKind;
import com.haochat.rtc.api.RtcContracts.NetworkType;
import com.haochat.rtc.api.RtcContracts.QualityLevel;
import com.haochat.rtc.api.RtcContracts.QualitySample;
import com.haochat.rtc.api.RtcContracts.SignalType;
import com.haochat.rtc.api.RtcContracts.SignalingEnvelope;
import com.haochat.rtc.api.RtcContracts.TenantPolicy;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/rtc")
public class RtcCallController {
    private final RtcCallService service;

    public RtcCallController(RtcCallService service) { this.service = service; }

    @PostMapping("/calls")
    @ResponseStatus(HttpStatus.CREATED)
    Call create(@Valid @RequestBody CreateCallRequest body, HttpServletRequest request) {
        return service.create(actor(request), body.conversationId(), body.mediaKind(), body.idempotencyKey(), requestId(request));
    }

    @GetMapping("/calls/{callId}")
    Call get(@PathVariable UUID callId, HttpServletRequest request) { return service.get(actor(request), callId); }

    @GetMapping("/calls")
    List<CallHistory> history(@RequestParam(defaultValue = "50") int limit, HttpServletRequest request) {
        return service.history(actor(request), limit);
    }

    @PostMapping("/calls/{callId}/ring")
    Call ring(@PathVariable UUID callId, @Valid @RequestBody VersionedCommand body, HttpServletRequest request) {
        return service.ring(actor(request), callId, body.expectedVersion(), body.idempotencyKey(), requestId(request));
    }

    @PostMapping("/calls/{callId}/accept")
    Call accept(@PathVariable UUID callId, @Valid @RequestBody VersionedCommand body, HttpServletRequest request) {
        return service.accept(actor(request), callId, body.expectedVersion(), body.idempotencyKey(), requestId(request));
    }

    @PostMapping("/calls/{callId}/reject")
    Call reject(@PathVariable UUID callId, @Valid @RequestBody ReasonCommand body, HttpServletRequest request) {
        return service.reject(actor(request), callId, body.expectedVersion(), body.idempotencyKey(), body.reason(),
                requestId(request));
    }

    @PostMapping("/calls/{callId}/cancel")
    Call cancel(@PathVariable UUID callId, @Valid @RequestBody VersionedCommand body, HttpServletRequest request) {
        return service.cancel(actor(request), callId, body.expectedVersion(), body.idempotencyKey(), requestId(request));
    }

    @PostMapping("/calls/{callId}/connected")
    Call connected(@PathVariable UUID callId, @Valid @RequestBody VersionedCommand body, HttpServletRequest request) {
        return service.connected(actor(request), callId, body.expectedVersion(), body.idempotencyKey(), requestId(request));
    }

    @PostMapping("/calls/{callId}/disconnect")
    Call disconnect(@PathVariable UUID callId, @Valid @RequestBody VersionedCommand body, HttpServletRequest request) {
        return service.disconnect(actor(request), callId, body.expectedVersion(), body.idempotencyKey(), requestId(request));
    }

    @PostMapping("/calls/{callId}/reconnect")
    Call reconnect(@PathVariable UUID callId, @Valid @RequestBody VersionedCommand body, HttpServletRequest request) {
        return service.reconnect(actor(request), callId, body.expectedVersion(), body.idempotencyKey(), requestId(request));
    }

    @PostMapping("/calls/{callId}/hangup")
    Call hangup(@PathVariable UUID callId, @Valid @RequestBody ReasonCommand body, HttpServletRequest request) {
        return service.hangup(actor(request), callId, body.expectedVersion(), body.idempotencyKey(), body.reason(),
                requestId(request));
    }

    @PostMapping("/calls/{callId}/expire")
    Call expire(@PathVariable UUID callId, @Valid @RequestBody VersionedCommand body, HttpServletRequest request) {
        return service.expire(actor(request), callId, body.expectedVersion(), body.idempotencyKey(), requestId(request));
    }

    @PostMapping("/calls/{callId}/signals")
    SignalingEnvelope signal(@PathVariable UUID callId, @Valid @RequestBody SignalRequest body,
            HttpServletRequest request) {
        return service.signal(actor(request), callId, body.expectedVersion(), body.signalSequence(),
                body.idempotencyKey(), body.signalType(), body.expiresAt(), body.payload(), requestId(request));
    }

    @PostMapping("/calls/{callId}/media-session")
    MediaSession mediaSession(@PathVariable UUID callId, HttpServletRequest request) {
        return service.mediaSession(actor(request), callId, requestId(request));
    }

    @PostMapping("/calls/{callId}/quality")
    QualitySample quality(@PathVariable UUID callId, @Valid @RequestBody QualityRequest body,
            HttpServletRequest request) {
        return service.quality(actor(request), callId, body.idempotencyKey(), body.phase(), body.networkType(),
                body.qualityLevel(), body.rttMs(), body.jitterMs(), body.packetLossPercent(), body.bitrateKbps(),
                body.frameRate(), body.degradationReason(), body.failureCode(), body.sampledAt(), requestId(request));
    }

    private AuthPrincipal actor(HttpServletRequest request) { return AuthContext.require(request); }
    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }

    public record CreateCallRequest(@NotNull UUID conversationId, MediaKind mediaKind,
            @NotBlank @Size(max = 120) String idempotencyKey) { }
    public record VersionedCommand(@Min(1) long expectedVersion,
            @NotBlank @Size(max = 120) String idempotencyKey) { }
    public record ReasonCommand(@Min(1) long expectedVersion,
            @NotBlank @Size(max = 120) String idempotencyKey,
            @NotBlank @Size(max = 120) String reason) { }
    public record SignalRequest(@Min(1) long expectedVersion, @Min(1) long signalSequence,
            @NotBlank @Size(max = 120) String idempotencyKey, @NotNull SignalType signalType,
            @NotNull Instant expiresAt, @NotNull @Size(max = 16) Map<String, Object> payload) { }
    public record QualityRequest(@NotBlank @Size(max = 120) String idempotencyKey,
            @NotBlank @Size(max = 24) String phase, @NotNull NetworkType networkType,
            @NotNull QualityLevel qualityLevel, Integer rttMs, Integer jitterMs,
            java.math.BigDecimal packetLossPercent, Integer bitrateKbps, Integer frameRate,
            @Size(max = 40) String degradationReason, @Size(max = 60) String failureCode,
            @NotNull Instant sampledAt) { }
}

@RestController
@RequestMapping("/api/v1/admin/enterprise/rtc")
class RtcEnterpriseAdminController {
    private final RtcCallService service;
    RtcEnterpriseAdminController(RtcCallService service) { this.service = service; }

    @GetMapping("/policy")
    TenantPolicy policy(HttpServletRequest request) { return service.policy(AuthContext.require(request)); }

    @PatchMapping("/policy")
    TenantPolicy update(@Valid @RequestBody PolicyRequest body, HttpServletRequest request) {
        return service.updatePolicy(AuthContext.require(request), body.enabled(), body.mediaEnabled(),
                body.audioEnabled(), body.videoEnabled(), body.qualityTelemetryEnabled(),
                body.weakNetworkAudioFirst(), body.allowedMemberType(), body.maxConcurrentCalls(),
                body.maxConcurrentVideoCalls(), body.ringTimeoutSeconds(), body.reconnectTimeoutSeconds(),
                body.confirmation(), requestId(request));
    }

    @PatchMapping("/policy/mobile")
    TenantPolicy updateMobile(@Valid @RequestBody MobilePolicyRequest body, HttpServletRequest request) {
        return service.updatePolicyWithReason(AuthContext.require(request), body.enabled(), body.mediaEnabled(),
                body.audioEnabled(), body.videoEnabled(), body.qualityTelemetryEnabled(),
                body.weakNetworkAudioFirst(), body.allowedMemberType(), body.maxConcurrentCalls(),
                body.maxConcurrentVideoCalls(), body.ringTimeoutSeconds(), body.reconnectTimeoutSeconds(),
                body.reason(), body.confirmation(), body.idempotencyKey(), requestId(request));
    }

    @GetMapping("/audit")
    List<CallHistory> audit(@RequestParam(required = false) UUID userId,
            @RequestParam(defaultValue = "100") int limit, HttpServletRequest request) {
        return service.audit(AuthContext.require(request), userId, limit);
    }

    @GetMapping("/quality-audit")
    List<QualitySample> qualityAudit(@RequestParam(required = false) UUID callId,
            @RequestParam(defaultValue = "100") int limit, HttpServletRequest request) {
        return service.qualityAudit(AuthContext.require(request), callId, limit);
    }

    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }

    record PolicyRequest(boolean enabled, boolean mediaEnabled, boolean audioEnabled, boolean videoEnabled,
            boolean qualityTelemetryEnabled, boolean weakNetworkAudioFirst,
            @NotBlank @Size(max = 20) String allowedMemberType,
            @Min(1) @Max(1000) int maxConcurrentCalls,
            @Min(1) @Max(200) int maxConcurrentVideoCalls,
            @Min(10) @Max(120) int ringTimeoutSeconds,
            @Min(5) @Max(120) int reconnectTimeoutSeconds,
            @NotBlank @Size(max = 60) String confirmation) { }
    record MobilePolicyRequest(boolean enabled, boolean mediaEnabled, boolean audioEnabled, boolean videoEnabled,
            boolean qualityTelemetryEnabled, boolean weakNetworkAudioFirst,
            @NotBlank @Size(max = 20) String allowedMemberType,
            @Min(1) @Max(1000) int maxConcurrentCalls,
            @Min(1) @Max(200) int maxConcurrentVideoCalls,
            @Min(10) @Max(120) int ringTimeoutSeconds,
            @Min(5) @Max(120) int reconnectTimeoutSeconds,
            @NotBlank @Size(min = 2, max = 500) String reason,
            @NotBlank @Size(max = 60) String confirmation,
            @NotBlank @Size(max = 120) String idempotencyKey) { }
}
