package com.haochat.rtc.api;

import com.haochat.identity.AuthPrincipal;
import java.time.Instant;
import java.util.UUID;

/** Supplier-neutral meeting media boundary. Implementations must not report active media before preparation succeeds. */
public interface RtcMeetingMediaAdapter {
    String adapterName();
    boolean screenShareAvailable();
    String unavailableReason();
    MeetingMediaSession prepareParticipantMedia(AuthPrincipal actor, UUID meetingId, String mediaKind,
            String requestId);
    MeetingMediaSession prepareScreenShare(AuthPrincipal actor, UUID meetingId, String requestId);

    record MeetingMediaSession(String adapterName, String connectionReference, Instant expiresAt) { }
}
