package com.haochat.rtc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.identity.AuthPrincipal;
import com.haochat.rtc.api.RtcContracts.MediaKind;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class DisabledRtcMediaAdapterTest {
    private final AuthPrincipal actor = new AuthPrincipal(
            UUID.randomUUID(), UUID.randomUUID(), "member", "成员", "MEMBER");

    @Test
    void defaultAdapterNeverSignsConnectableSession() {
        DisabledRtcMediaAdapter adapter = new DisabledRtcMediaAdapter(false);
        ResponseStatusException failure = assertThrows(ResponseStatusException.class,
                () -> adapter.createSession(actor, UUID.randomUUID(), MediaKind.AUDIO, "request"));
        assertThat(failure.getStatusCode().value()).isEqualTo(503);
        assertThat(adapter.available()).isFalse();
        assertThat(adapter.adapterName()).isEqualTo("disabled");
    }

    @Test
    void enablingBoundaryStillDoesNotPretendMediaExists() {
        DisabledRtcMediaAdapter adapter = new DisabledRtcMediaAdapter(true);
        ResponseStatusException failure = assertThrows(ResponseStatusException.class,
                () -> adapter.createSession(actor, UUID.randomUUID(), MediaKind.AUDIO, "request"));
        assertThat(failure.getReason()).contains("配置不完整");
    }
}
