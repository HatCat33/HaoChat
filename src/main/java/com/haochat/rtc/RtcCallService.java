package com.haochat.rtc;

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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Stable RTC application port. Persistence and media implementations remain behind adapters. */
public abstract class RtcCallService {
    public abstract Call create(AuthPrincipal actor, UUID conversationId, String idempotencyKey, String requestId);
    public abstract Call create(AuthPrincipal actor, UUID conversationId, MediaKind mediaKind,
            String idempotencyKey, String requestId);
    public abstract Call get(AuthPrincipal actor, UUID callId);
    public abstract List<CallHistory> history(AuthPrincipal actor, int limit);
    public abstract Call ring(AuthPrincipal actor, UUID callId, long expectedVersion, String idempotencyKey,
            String requestId);
    public abstract Call accept(AuthPrincipal actor, UUID callId, long expectedVersion, String idempotencyKey,
            String requestId);
    public abstract Call reject(AuthPrincipal actor, UUID callId, long expectedVersion, String idempotencyKey,
            String reason, String requestId);
    public abstract Call cancel(AuthPrincipal actor, UUID callId, long expectedVersion, String idempotencyKey,
            String requestId);
    public abstract Call connected(AuthPrincipal actor, UUID callId, long expectedVersion, String idempotencyKey,
            String requestId);
    public abstract Call disconnect(AuthPrincipal actor, UUID callId, long expectedVersion, String idempotencyKey,
            String requestId);
    public abstract Call reconnect(AuthPrincipal actor, UUID callId, long expectedVersion, String idempotencyKey,
            String requestId);
    public abstract Call hangup(AuthPrincipal actor, UUID callId, long expectedVersion, String idempotencyKey,
            String reason, String requestId);
    public abstract Call expire(AuthPrincipal actor, UUID callId, long expectedVersion, String idempotencyKey,
            String requestId);
    public abstract SignalingEnvelope signal(AuthPrincipal actor, UUID callId, long expectedVersion,
            long signalSequence, String idempotencyKey, SignalType signalType, Instant expiresAt,
            Map<String, Object> payload, String requestId);
    public abstract MediaSession mediaSession(AuthPrincipal actor, UUID callId, String requestId);
    public abstract QualitySample quality(AuthPrincipal actor, UUID callId, String idempotencyKey, String phase,
            NetworkType networkType, QualityLevel qualityLevel, Integer rttMs, Integer jitterMs,
            java.math.BigDecimal packetLossPercent, Integer bitrateKbps, Integer frameRate,
            String degradationReason, String failureCode, Instant sampledAt, String requestId);
    public abstract List<QualitySample> qualityAudit(AuthPrincipal actor, UUID callId, int limit);
    public abstract TenantPolicy policy(AuthPrincipal actor);
    public abstract TenantPolicy updatePolicy(AuthPrincipal actor, boolean enabled, boolean mediaEnabled,
            String allowedMemberType, int maxConcurrentCalls, int ringTimeoutSeconds, int reconnectTimeoutSeconds,
            String confirmation, String requestId);
    public abstract TenantPolicy updatePolicy(AuthPrincipal actor, boolean enabled, boolean mediaEnabled,
            boolean audioEnabled, boolean videoEnabled, boolean qualityTelemetryEnabled,
            boolean weakNetworkAudioFirst, String allowedMemberType, int maxConcurrentCalls,
            int maxConcurrentVideoCalls, int ringTimeoutSeconds, int reconnectTimeoutSeconds,
            String confirmation, String requestId);
    public TenantPolicy updatePolicyWithReason(AuthPrincipal actor, boolean enabled, boolean mediaEnabled,
            boolean audioEnabled, boolean videoEnabled, boolean qualityTelemetryEnabled,
            boolean weakNetworkAudioFirst, String allowedMemberType, int maxConcurrentCalls,
            int maxConcurrentVideoCalls, int ringTimeoutSeconds, int reconnectTimeoutSeconds,
            String reason, String confirmation, String requestId) {
        return updatePolicy(actor, enabled, mediaEnabled, audioEnabled, videoEnabled, qualityTelemetryEnabled,
                weakNetworkAudioFirst, allowedMemberType, maxConcurrentCalls, maxConcurrentVideoCalls,
                ringTimeoutSeconds, reconnectTimeoutSeconds, confirmation, requestId);
    }
    public TenantPolicy updatePolicyWithReason(AuthPrincipal actor, boolean enabled, boolean mediaEnabled,
            boolean audioEnabled, boolean videoEnabled, boolean qualityTelemetryEnabled,
            boolean weakNetworkAudioFirst, String allowedMemberType, int maxConcurrentCalls,
            int maxConcurrentVideoCalls, int ringTimeoutSeconds, int reconnectTimeoutSeconds,
            String reason, String confirmation, String idempotencyKey, String requestId) {
        return updatePolicyWithReason(actor, enabled, mediaEnabled, audioEnabled, videoEnabled,
                qualityTelemetryEnabled, weakNetworkAudioFirst, allowedMemberType, maxConcurrentCalls,
                maxConcurrentVideoCalls, ringTimeoutSeconds, reconnectTimeoutSeconds, reason, confirmation,
                requestId);
    }
    public abstract List<CallHistory> audit(AuthPrincipal actor, UUID userId, int limit);
}
