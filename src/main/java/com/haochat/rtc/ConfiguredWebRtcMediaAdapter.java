package com.haochat.rtc;

import com.haochat.identity.AuthPrincipal;
import com.haochat.rtc.api.RtcContracts.IceServer;
import com.haochat.rtc.api.RtcContracts.MediaKind;
import com.haochat.rtc.api.RtcContracts.MediaSession;
import com.haochat.rtc.api.RtcMediaAdapter;
import com.haochat.rtc.api.IceConfiguration;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Creates short-lived ICE credentials only; media packets never traverse the application server. */
@Component
@ConditionalOnProperty(name = "haochat.rtc.adapter", havingValue = "webrtc")
public class ConfiguredWebRtcMediaAdapter implements RtcMediaAdapter {
    private final List<String> stunUrls;
    private final List<String> turnUrls;
    private final String turnSharedSecret;
    private final int credentialTtlSeconds;

    public ConfiguredWebRtcMediaAdapter(
            @Value("${haochat.rtc.stun-urls:}") String stunUrls,
            @Value("${haochat.rtc.turn-urls:}") String turnUrls,
            @Value("${haochat.rtc.turn-shared-secret:}") String turnSharedSecret,
            @Value("${haochat.rtc.credential-ttl-seconds:600}") int credentialTtlSeconds) {
        this.stunUrls = IceConfiguration.urls(stunUrls);
        this.turnUrls = IceConfiguration.urls(turnUrls);
        this.turnSharedSecret = turnSharedSecret;
        this.credentialTtlSeconds = credentialTtlSeconds;
    }

    @Override public String adapterName() { return "webrtc-ice-v1"; }
    @Override public boolean available() {
        return IceConfiguration.valid(stunUrls, turnUrls) && IceConfiguration.validSecret(turnSharedSecret)
                && IceConfiguration.validLifetime(Integer.toString(credentialTtlSeconds));
    }
    @Override public String unavailableReason() {
        return "需要有效的 STUN、含 TLS 的 TURN 地址、共享密钥和有效凭据期限";
    }

    @Override
    public MediaSession createSession(AuthPrincipal actor, UUID callId, MediaKind mediaKind, String requestId) {
        if (!available()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "RTC_MEDIA_UNAVAILABLE: " + unavailableReason());
        Instant expiresAt = Instant.now().plusSeconds(credentialTtlSeconds);
        String username = expiresAt.getEpochSecond() + ":" + actor.tenantId() + ":" + actor.userId();
        List<IceServer> servers = new ArrayList<>();
        servers.add(new IceServer(stunUrls, null, null, expiresAt));
        servers.add(new IceServer(turnUrls, username, hmacSha1(username, turnSharedSecret), expiresAt));
        return new MediaSession(callId, actor.userId(), mediaKind, adapterName(),
                UUID.randomUUID().toString(), servers, expiresAt);
    }

    private static String hmacSha1(String value, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return Base64.getEncoder().encodeToString(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("无法签发 TURN 临时凭据", exception);
        }
    }
}
