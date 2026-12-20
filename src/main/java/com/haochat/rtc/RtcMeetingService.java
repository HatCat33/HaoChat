package com.haochat.rtc;

import com.haochat.identity.AuthPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public abstract class RtcMeetingService {
    public enum State { LOBBY, ACTIVE, ENDED }
    public enum Role { HOST, CO_HOST, MEMBER }
    public enum ParticipantStatus { INVITED, JOINED, LEFT, REMOVED }
    public record Meeting(UUID id, UUID tenantId, UUID groupId, UUID createdBy, String title, State state,
            boolean locked, int capacity, long version, long sequence, String recordingState,
            Instant createdAt, Instant startedAt, Instant endedAt, List<Participant> participants) { }
    public record Participant(UUID userId, String displayName, Role role, ParticipantStatus status,
            UUID activeDeviceId, boolean microphoneMuted, boolean speakingAllowed, boolean cameraEnabled,
            boolean screenSharing, long version, Instant joinedAt, Instant leftAt) { }
    public record Policy(boolean enabled, int maxParticipants, boolean memberVideoEnabled,
            boolean screenShareEnabled, boolean recordingEnabled, Instant updatedAt) { }
    public record MediaSession(UUID id, UUID meetingId, UUID userId, UUID deviceId, String mediaKind,
            String state, String adapterName, String connectionReference, Instant createdAt, Instant expiresAt) { }

    public abstract Meeting create(AuthPrincipal actor, UUID groupId, String title, List<UUID> invitees,
            String idempotencyKey, String requestId);
    public abstract Meeting get(AuthPrincipal actor, UUID meetingId);
    public abstract List<Meeting> groupMeetings(AuthPrincipal actor, UUID groupId, int limit);
    public abstract Meeting join(AuthPrincipal actor, UUID meetingId, long expectedVersion, String key, String requestId);
    public abstract Meeting leave(AuthPrincipal actor, UUID meetingId, long expectedVersion, String key, String requestId);
    public abstract Meeting end(AuthPrincipal actor, UUID meetingId, long expectedVersion, String key,
            String confirmation, String requestId);
    public abstract Meeting invite(AuthPrincipal actor, UUID meetingId, UUID userId, long expectedVersion,
            String key, String requestId);
    public abstract Meeting govern(AuthPrincipal actor, UUID meetingId, UUID userId, String action,
            long expectedVersion, String key, String requestId);
    public abstract Meeting lock(AuthPrincipal actor, UUID meetingId, boolean locked, long expectedVersion,
            String key, String requestId);
    public abstract Meeting screenShare(AuthPrincipal actor, UUID meetingId, boolean enabled, long expectedVersion,
            String key, boolean privacyAcknowledged, String requestId);
    public abstract MediaSession mediaSession(AuthPrincipal actor, UUID meetingId, String mediaKind,
            String idempotencyKey, String requestId);
    public abstract Meeting updateSelfMedia(AuthPrincipal actor, UUID meetingId, boolean microphoneMuted,
            boolean cameraEnabled, long expectedVersion, String idempotencyKey, String requestId);
    public abstract Policy policy(AuthPrincipal actor);
    public abstract Policy updatePolicy(AuthPrincipal actor, boolean enabled, int maxParticipants,
            boolean memberVideoEnabled, boolean screenShareEnabled, boolean recordingEnabled,
            String confirmation, String requestId);
    public abstract List<Meeting> audit(AuthPrincipal actor, int limit);
}
