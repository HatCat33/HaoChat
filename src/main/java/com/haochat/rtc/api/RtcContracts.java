package com.haochat.rtc.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Supplier-neutral call, signaling and media contracts. */
public final class RtcContracts {
    private RtcContracts() { }

    public enum CallState {
        INVITING, RINGING, CONNECTING, CONNECTED, RECONNECTING,
        REJECTED, CANCELLED, BUSY, TIMED_OUT, ENDED, FAILED
    }

    public enum ParticipantState { INVITED, RINGING, JOINING, CONNECTED, RECONNECTING, LEFT, REJECTED, FAILED }

    public enum MediaKind { AUDIO, VIDEO }

    public enum NetworkType { WIFI, CELLULAR, ETHERNET, VPN, OFFLINE, UNKNOWN }

    public enum QualityLevel { GOOD, FAIR, POOR, CRITICAL, UNKNOWN }

    public enum SignalType { OFFER, ANSWER, ICE_CANDIDATE, ICE_COMPLETE }

    public record Call(UUID id, UUID tenantId, UUID conversationId, UUID initiatorUserId, UUID calleeUserId,
            UUID initiatorDeviceId, UUID acceptedDeviceId, MediaKind mediaKind, CallState state, String endReason, long version,
            long sequence, Instant createdAt, Instant ringingAt, Instant acceptedAt, Instant connectedAt,
            Instant endedAt, Instant expiresAt) { }

    public record Participant(UUID callId, UUID userId, ParticipantState state, String deviceId, long version) { }

    public record IceServer(List<String> urls, String username, String credential, Instant expiresAt) {
        public IceServer { urls = List.copyOf(urls); }
        @Override public String toString() { return "IceServer[redacted]"; }
    }

    public record MediaSession(UUID callId, UUID participantUserId, MediaKind kind, String adapterName,
            String connectionReference, List<IceServer> iceServers, Instant expiresAt) {
        public MediaSession { iceServers = List.copyOf(iceServers); }
        @Override public String toString() { return "MediaSession[redacted]"; }
    }

    public record SignalingEnvelope(String contractVersion, UUID eventId, UUID callId, long sequence,
            String idempotencyKey, String type, UUID actorUserId, Instant occurredAt, Instant expiresAt,
            Map<String, Object> payload) {
        public SignalingEnvelope {
            payload = payload == null ? Map.of() : Map.copyOf(payload);
        }
    }

    public record TenantPolicy(boolean enabled, boolean mediaEnabled, boolean audioEnabled, boolean videoEnabled,
            boolean qualityTelemetryEnabled, boolean weakNetworkAudioFirst, String allowedMemberType,
            int maxConcurrentCalls, int maxConcurrentVideoCalls, int ringTimeoutSeconds,
            int reconnectTimeoutSeconds, Instant updatedAt) { }

    public record QualitySample(UUID id, UUID callId, UUID actorUserId, String phase, NetworkType networkType,
            QualityLevel qualityLevel, Integer rttMs, Integer jitterMs, java.math.BigDecimal packetLossPercent,
            Integer bitrateKbps, Integer frameRate, String degradationReason, String failureCode,
            Instant sampledAt) { }

    public record CallHistory(UUID id, UUID conversationId, UUID initiatorUserId, UUID calleeUserId,
            CallState state, String endReason, long version, Instant createdAt, Instant connectedAt,
            Instant endedAt) { }
}
