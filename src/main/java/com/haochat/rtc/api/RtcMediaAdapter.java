package com.haochat.rtc.api;

import com.haochat.identity.AuthPrincipal;
import com.haochat.rtc.api.RtcContracts.MediaKind;
import com.haochat.rtc.api.RtcContracts.MediaSession;
import java.util.UUID;

public interface RtcMediaAdapter {
    String adapterName();
    boolean available();
    String unavailableReason();
    MediaSession createSession(AuthPrincipal actor, UUID callId, MediaKind mediaKind, String requestId);
}
