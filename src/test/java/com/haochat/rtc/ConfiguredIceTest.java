package com.haochat.rtc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.identity.AuthPrincipal;
import com.haochat.rtc.api.RtcContracts.MediaKind;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

class ConfiguredIceTest {
    private final AuthPrincipal actor = new AuthPrincipal(
            UUID.randomUUID(), UUID.randomUUID(), "member", "成员", "MEMBER");
    private final String secret = UUID.randomUUID().toString();

    @Test
    void rejectsMissingTlsAndInvalidEndpointsBeforeCreatingSession() {
        for (String turn : List.of("", "turn:server.invalid", "turns:server.invalid?transport=udp",
                "turns:server.invalid:65536", "turns:host/path", "turns:host#frag", "turns:user@host",
                "turns:server.invalid,", "turns:server.invalid,stun:other.invalid", "turns:server.invalid:")) {
            var adapter = new ConfiguredWebRtcMediaAdapter("stun:host", turn, secret, 600);
            assertThat(adapter.available()).isFalse();
            var failure = assertThrows(ResponseStatusException.class,
                    () -> adapter.createSession(actor, UUID.randomUUID(), MediaKind.VIDEO, "request"));
            assertThat(failure.getStatusCode().value()).isEqualTo(503);
        }
        assertThat(new ConfiguredWebRtcMediaAdapter("turn:host", "turns:host", secret, 600).available()).isFalse();
    }

    @Test
    void invalidCredentialSettingsBlockIssuanceInsteadOfClamping() {
        for (String invalid : List.of("", "s".repeat(31), "change-me".repeat(6), secret + " ", secret + "\n")) {
            var adapter = new ConfiguredWebRtcMediaAdapter("stun:host", "turns:host", invalid, 600);
            assertThat(adapter.available()).isFalse();
            assertThrows(ResponseStatusException.class,
                    () -> adapter.createSession(actor, UUID.randomUUID(), MediaKind.AUDIO, "request"));
        }
        for (int ttl : List.of(0, 59, 60, 3600, 3601)) {
            var adapter = new ConfiguredWebRtcMediaAdapter("stun:host", "turns:host", secret, ttl);
            assertThat(adapter.available()).isEqualTo(ttl == 60 || ttl == 3600);
        }
    }

    @Test
    void keepsWireFieldsButNeverIncludesCredentialsInDiagnostics() {
        var adapter = new ConfiguredWebRtcMediaAdapter("stun:host.invalid:3478",
                "turns:host.invalid:5349?transport=tcp,turn:[::1]:3478?transport=udp", secret, 600);
        UUID call = UUID.randomUUID();
        var session = adapter.createSession(actor, call, MediaKind.AUDIO, "request");
        var relay = session.iceServers().getLast();
        assertThat(relay.urls()).hasSize(2);
        assertThat(relay.expiresAt()).isEqualTo(session.expiresAt());
        assertThat(session.toString() + relay).doesNotContain(relay.username(), relay.credential(),
                "host.invalid", secret, session.connectionReference());
        var wire = new ObjectMapper().valueToTree(session);
        assertThat(wire.get("callId").asString()).isEqualTo(call.toString());
        assertThat(wire.get("participantUserId").asString()).isEqualTo(actor.userId().toString());
        assertThat(wire.get("iceServers").get(1).get("credential").asString()).isEqualTo(relay.credential());
    }
}
