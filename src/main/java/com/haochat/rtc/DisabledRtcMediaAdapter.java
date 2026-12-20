package com.haochat.rtc;

import com.haochat.identity.AuthPrincipal;
import com.haochat.rtc.api.RtcContracts.MediaKind;
import com.haochat.rtc.api.RtcContracts.MediaSession;
import com.haochat.rtc.api.RtcMediaAdapter;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@ConditionalOnProperty(name = "haochat.rtc.adapter", havingValue = "disabled", matchIfMissing = true)
public class DisabledRtcMediaAdapter implements RtcMediaAdapter {
    private final boolean enabled;

    public DisabledRtcMediaAdapter(@Value("${haochat.rtc.enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    @Override public String adapterName() { return "disabled"; }

    @Override public boolean available() { return false; }

    @Override public String unavailableReason() {
        return enabled ? "RTC 媒体配置不完整" : "实时通话媒体功能未启用";
    }

    @Override
    public MediaSession createSession(AuthPrincipal actor, UUID callId, MediaKind mediaKind, String requestId) {
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, unavailableReason());
    }
}
