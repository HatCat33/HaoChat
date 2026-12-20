package com.haochat.rtc;

import com.haochat.identity.AuthPrincipal;
import com.haochat.rtc.api.RtcMeetingMediaAdapter;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@ConditionalOnProperty(name = "haochat.rtc.meeting-adapter", havingValue = "disabled", matchIfMissing = true)
public class DisabledRtcMeetingMediaAdapter implements RtcMeetingMediaAdapter {
    @Override public String adapterName() { return "disabled"; }
    @Override public boolean screenShareAvailable() { return false; }
    @Override public String unavailableReason() { return "未配置经审计的会议屏幕共享引擎"; }

    @Override
    public MeetingMediaSession prepareParticipantMedia(AuthPrincipal actor, UUID meetingId, String mediaKind,
            String requestId) {
        throw unavailable();
    }

    @Override
    public MeetingMediaSession prepareScreenShare(AuthPrincipal actor, UUID meetingId, String requestId) {
        throw unavailable();
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "RTC_MEETING_MEDIA_UNAVAILABLE: " + unavailableReason());
    }
}
