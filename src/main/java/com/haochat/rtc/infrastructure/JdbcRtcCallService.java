package com.haochat.rtc.infrastructure;

import com.haochat.identity.AuthPrincipal;
import com.haochat.messaging.api.RealtimePublisher;
import com.haochat.rtc.RtcCallService;
import com.haochat.rtc.api.RtcContracts.Call;
import com.haochat.rtc.api.RtcContracts.CallHistory;
import com.haochat.rtc.api.RtcContracts.CallState;
import com.haochat.rtc.api.RtcContracts.MediaKind;
import com.haochat.rtc.api.RtcContracts.MediaSession;
import com.haochat.rtc.api.RtcContracts.NetworkType;
import com.haochat.rtc.api.RtcContracts.QualityLevel;
import com.haochat.rtc.api.RtcContracts.QualitySample;
import com.haochat.rtc.api.RtcContracts.SignalType;
import com.haochat.rtc.api.RtcContracts.SignalingEnvelope;
import com.haochat.rtc.api.RtcContracts.TenantPolicy;
import com.haochat.rtc.api.RtcMediaAdapter;
import com.haochat.shared.audit.AuditLogPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class JdbcRtcCallService extends RtcCallService {
    private static final Set<CallState> TERMINAL = Set.of(CallState.REJECTED, CallState.CANCELLED, CallState.BUSY,
            CallState.TIMED_OUT, CallState.ENDED, CallState.FAILED);
    private final JdbcTemplate jdbc;
    private final RealtimePublisher realtime;
    private final AuditLogPort audit;
    private final RtcMediaAdapter media;
    private final ObjectMapper objectMapper;

    public JdbcRtcCallService(JdbcTemplate jdbc, RealtimePublisher realtime, AuditLogPort audit,
            RtcMediaAdapter media, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.realtime = realtime;
        this.audit = audit;
        this.media = media;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public Call create(AuthPrincipal actor, UUID conversationId, String key, String requestId) {
        return create(actor, conversationId, MediaKind.AUDIO, key, requestId);
    }

    @Override
    @Transactional
    public Call create(AuthPrincipal actor, UUID conversationId, MediaKind requestedKind, String key, String requestId) {
        requireDevice(actor);
        requireKey(key);
        TenantPolicy policy = requirePolicy(actor, true);
        MediaKind mediaKind = requestedKind == null ? MediaKind.AUDIO : requestedKind;
        if (mediaKind == MediaKind.AUDIO && !policy.audioEnabled()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "RTC_AUDIO_DISABLED: 企业未启用音频通话");
        }
        if (mediaKind == MediaKind.VIDEO && !policy.videoEnabled()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "RTC_VIDEO_DISABLED: 企业未启用视频通话");
        }
        Call duplicate = duplicate(actor, key);
        if (duplicate != null) return duplicate;
        Map<String, Object> conversation = requireConversation(actor, conversationId);
        UUID low = (UUID) conversation.get("participant_low_id");
        UUID high = (UUID) conversation.get("participant_high_id");
        UUID callee = actor.userId().equals(low) ? high : low;
        requireCallableMember(actor.tenantId(), callee, policy.allowedMemberType());
        requireContactAllowed(actor.tenantId(), actor.userId(), callee);
        if (!online(actor.tenantId(), callee)) {
            throw conflict("RTC_PEER_OFFLINE: 对端当前离线");
        }
        Integer activeCount = jdbc.queryForObject("SELECT COUNT(*) FROM rtc_calls WHERE tenant_id = ? "
                + "AND state IN ('INVITING','RINGING','CONNECTING','CONNECTED','RECONNECTING')", Integer.class,
                actor.tenantId());
        if (activeCount != null && activeCount >= policy.maxConcurrentCalls()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "RTC_CAPACITY_EXCEEDED: 企业并发通话已满");
        }
        if (mediaKind == MediaKind.VIDEO) {
            Integer videoCount = jdbc.queryForObject("SELECT COUNT(*) FROM rtc_calls WHERE tenant_id=? "
                    + "AND media_kind='VIDEO' AND state IN ('INVITING','RINGING','CONNECTING','CONNECTED','RECONNECTING')",
                    Integer.class, actor.tenantId());
            if (videoCount != null && videoCount >= policy.maxConcurrentVideoCalls()) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "RTC_VIDEO_CAPACITY_EXCEEDED: 企业视频通话并发已满");
            }
        }
        if (busy(actor.tenantId(), actor.userId()) || busy(actor.tenantId(), callee)) {
            throw conflict("RTC_USER_BUSY: 呼叫方或对端正在通话");
        }
        UUID callId = UUID.randomUUID();
        Instant now = Instant.now();
        Instant expires = now.plusSeconds(policy.ringTimeoutSeconds());
        jdbc.update("INSERT INTO rtc_calls (id,tenant_id,conversation_id,initiator_user_id,callee_user_id,"
                + "initiator_device_id,media_kind,state,version,last_event_sequence,created_at,expires_at,updated_at) "
                + "VALUES (?,?,?,?,?,?,?,'INVITING',1,1,?,?,?)", callId, actor.tenantId(), conversationId,
                actor.userId(), callee, actor.deviceId(), mediaKind.name(), Timestamp.from(now), Timestamp.from(expires),
                Timestamp.from(now));
        jdbc.update("INSERT INTO rtc_call_participants (tenant_id,call_id,user_id,role,state,active_device_id) "
                + "VALUES (?,?,?,'CALLER','JOINING',?),(?,?,?,'CALLEE','INVITED',NULL)", actor.tenantId(), callId,
                actor.userId(), actor.deviceId(), actor.tenantId(), callId, callee);
        Call result = getInternal(actor.tenantId(), callId);
        event(actor, result, "rtc.call.invited", requestId, Map.of());
        command(actor, result, key, "CREATE", null);
        audit(actor, "RTC_CALL_CREATED", result, requestId);
        publish(result, "rtc.call.invited");
        return result;
    }

    @Override public Call get(AuthPrincipal actor, UUID callId) { return requireParticipant(actor, callId); }
    @Override public List<CallHistory> history(AuthPrincipal actor, int limit) {
        return histories(actor.tenantId(), actor.userId(), limit);
    }

    @Override public Call ring(AuthPrincipal actor, UUID callId, long version, String key, String requestId) {
        Call call = requireParticipant(actor, callId);
        requireUser(actor, call.initiatorUserId(), "只有呼叫方可以发送振铃状态");
        return transition(actor, call, version, key, "RING", Set.of(CallState.INVITING), CallState.RINGING, null,
                requestId);
    }

    @Override public Call accept(AuthPrincipal actor, UUID callId, long version, String key, String requestId) {
        Call call = requireParticipant(actor, callId);
        requireUser(actor, call.calleeUserId(), "只有被叫方可以接听");
        if (call.acceptedDeviceId() != null && !call.acceptedDeviceId().equals(actor.deviceId())) {
            throw conflict("RTC_ANSWERED_ELSEWHERE: 已由其他设备接听");
        }
        return transition(actor, call, version, key, "ACCEPT", Set.of(CallState.INVITING, CallState.RINGING),
                CallState.CONNECTING, null, requestId);
    }

    @Override public Call reject(AuthPrincipal actor, UUID callId, long version, String key, String reason,
            String requestId) {
        Call call = requireParticipant(actor, callId);
        requireUser(actor, call.calleeUserId(), "只有被叫方可以拒绝");
        return transition(actor, call, version, key, "REJECT", Set.of(CallState.INVITING, CallState.RINGING),
                CallState.REJECTED, cleanReason(reason), requestId);
    }

    @Override public Call cancel(AuthPrincipal actor, UUID callId, long version, String key, String requestId) {
        Call call = requireParticipant(actor, callId);
        requireUser(actor, call.initiatorUserId(), "只有呼叫方可以取消");
        return transition(actor, call, version, key, "CANCEL", Set.of(CallState.INVITING, CallState.RINGING),
                CallState.CANCELLED, "CALLER_CANCELLED", requestId);
    }

    @Override public Call connected(AuthPrincipal actor, UUID callId, long version, String key, String requestId) {
        Call call = requireParticipant(actor, callId);
        requireAcceptedDevice(actor, call);
        if (!media.available()) throw unavailable("RTC_MEDIA_UNAVAILABLE: " + media.unavailableReason());
        return transition(actor, call, version, key, "CONNECTED", Set.of(CallState.CONNECTING),
                CallState.CONNECTED, null, requestId);
    }

    @Override public Call disconnect(AuthPrincipal actor, UUID callId, long version, String key, String requestId) {
        return transition(actor, requireParticipant(actor, callId), version, key, "DISCONNECT",
                Set.of(CallState.CONNECTED), CallState.RECONNECTING, null, requestId);
    }

    @Override public Call reconnect(AuthPrincipal actor, UUID callId, long version, String key, String requestId) {
        return transition(actor, requireParticipant(actor, callId), version, key, "RECONNECT",
                Set.of(CallState.RECONNECTING), CallState.CONNECTED, null, requestId);
    }

    @Override public Call hangup(AuthPrincipal actor, UUID callId, long version, String key, String reason,
            String requestId) {
        return transition(actor, requireParticipant(actor, callId), version, key, "HANGUP",
                Set.of(CallState.CONNECTING, CallState.CONNECTED, CallState.RECONNECTING), CallState.ENDED,
                cleanReason(reason), requestId);
    }

    @Override public Call expire(AuthPrincipal actor, UUID callId, long version, String key, String requestId) {
        Call call = requireParticipant(actor, callId);
        if (Instant.now().isBefore(call.expiresAt())) throw conflict("RTC_CALL_NOT_EXPIRED: 呼叫尚未超时");
        return transition(actor, call, version, key, "EXPIRE",
                Set.of(CallState.INVITING, CallState.RINGING, CallState.CONNECTING, CallState.RECONNECTING),
                CallState.TIMED_OUT, "TIMEOUT", requestId);
    }

    @Override
    @Transactional
    public SignalingEnvelope signal(AuthPrincipal actor, UUID callId, long expectedVersion, long signalSequence,
            String key, SignalType type, Instant expiresAt, Map<String, Object> payload, String requestId) {
        requireDevice(actor);
        Call call = requireParticipant(actor, callId);
        requireVersion(call, expectedVersion);
        if (!Set.of(CallState.CONNECTING, CallState.CONNECTED, CallState.RECONNECTING).contains(call.state())) {
            throw conflict("RTC_SIGNAL_STATE_INVALID: 当前状态不能发送信令");
        }
        Instant now = Instant.now();
        if (expiresAt == null || !expiresAt.isAfter(now) || expiresAt.isAfter(now.plusSeconds(120))) {
            throw new ResponseStatusException(HttpStatus.GONE, "RTC_SIGNAL_EXPIRED: 信令已过期或有效期过长");
        }
        requireKey(key);
        Map<String, Object> safePayload = payload == null ? Map.of() : Map.copyOf(payload);
        String json = json(safePayload);
        if (json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 65_536) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "RTC_SIGNAL_TOO_LARGE: 信令超过 64 KiB");
        }
        List<Map<String, Object>> duplicates = jdbc.queryForList("SELECT id,signal_sequence,signal_type,created_at,"
                + "expires_at,payload_json FROM rtc_signaling_messages WHERE tenant_id=? AND sender_user_id=? "
                + "AND idempotency_key=?", actor.tenantId(), actor.userId(), key);
        UUID target = peer(call, actor.userId());
        if (!duplicates.isEmpty()) {
            Map<String, Object> row = duplicates.getFirst();
            return envelope((UUID) row.get("id"), call, ((Number) row.get("signal_sequence")).longValue(), key,
                    SignalType.valueOf((String) row.get("signal_type")), actor.userId(),
                    ((Timestamp) row.get("created_at")).toInstant(), ((Timestamp) row.get("expires_at")).toInstant(),
                    readMap(row.get("payload_json")));
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO rtc_signaling_messages (id,tenant_id,call_id,sender_user_id,sender_device_id,"
                + "target_user_id,signal_type,signal_sequence,call_version,payload_json,idempotency_key,created_at,"
                + "expires_at) VALUES (?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?)", id, actor.tenantId(), callId,
                actor.userId(), actor.deviceId(), target, type.name(), signalSequence, call.version(), json, key,
                Timestamp.from(now), Timestamp.from(expiresAt));
        SignalingEnvelope envelope = envelope(id, call, signalSequence, key, type, actor.userId(), now, expiresAt,
                safePayload);
        realtime.publish(actor.tenantId(), target, "rtc.signal.v1", envelope,
                "rtc.signal:" + call.id() + ":" + id + ":" + target);
        audit.append(actor, "RTC_SIGNAL_SENT", "RTC_CALL", call.id().toString(), requestId,
                Map.of("signalType", type.name(), "signalSequence", signalSequence, "callVersion", call.version()));
        return envelope;
    }

    @Override public MediaSession mediaSession(AuthPrincipal actor, UUID callId, String requestId) {
        Call call = requireParticipant(actor, callId);
        if (!Set.of(CallState.CONNECTING, CallState.CONNECTED, CallState.RECONNECTING).contains(call.state())) {
            throw conflict("RTC_MEDIA_STATE_INVALID: 当前状态不能创建媒体会话");
        }
        TenantPolicy policy = requirePolicy(actor, true);
        if (!policy.mediaEnabled()) throw unavailable("RTC_MEDIA_DISABLED: 企业未启用媒体连接");
        return media.createSession(actor, callId, call.mediaKind(), requestId);
    }

    @Override
    @Transactional
    public QualitySample quality(AuthPrincipal actor, UUID callId, String key, String phase,
            NetworkType networkType, QualityLevel qualityLevel, Integer rttMs, Integer jitterMs,
            java.math.BigDecimal loss, Integer bitrateKbps, Integer frameRate, String degradationReason,
            String failureCode, Instant sampledAt, String requestId) {
        Call call = requireParticipant(actor, callId);
        TenantPolicy policy = requirePolicy(actor, true);
        if (!policy.qualityTelemetryEnabled()) throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "RTC_QUALITY_DISABLED: 企业未启用质量遥测");
        requireKey(key);
        if (!Set.of("CONNECTING", "CONNECTED", "RECONNECTING", "ENDED", "FAILED").contains(phase)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "RTC_QUALITY_PHASE_INVALID: 阶段无效");
        }
        Instant now = Instant.now();
        if (sampledAt == null || sampledAt.isBefore(call.createdAt().minusSeconds(5))
                || sampledAt.isAfter(now.plusSeconds(300))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "RTC_QUALITY_TIME_INVALID: 采样时间无效");
        }
        List<QualitySample> duplicate = qualityRows(actor.tenantId(), callId, actor.userId(), key, 1);
        if (!duplicate.isEmpty()) return duplicate.getFirst();
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO rtc_quality_samples (id,tenant_id,call_id,actor_user_id,actor_device_id,"
                + "idempotency_key,phase,network_type,quality_level,rtt_ms,jitter_ms,packet_loss_percent,"
                + "bitrate_kbps,frame_rate,degradation_reason,failure_code,sampled_at) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", id, actor.tenantId(), callId, actor.userId(),
                actor.deviceId(), key, phase, networkType.name(), qualityLevel.name(), rttMs, jitterMs, loss,
                bitrateKbps, frameRate, cleanOptional(degradationReason, 40), cleanOptional(failureCode, 60),
                Timestamp.from(sampledAt));
        audit.append(actor, "RTC_QUALITY_RECORDED", "RTC_CALL", callId.toString(), requestId,
                Map.of("phase", phase, "networkType", networkType.name(), "qualityLevel", qualityLevel.name(),
                        "mediaKind", call.mediaKind().name()));
        return qualityRows(actor.tenantId(), callId, actor.userId(), key, 1).getFirst();
    }

    @Override public List<QualitySample> qualityAudit(AuthPrincipal actor, UUID callId, int limit) {
        requireTenantAdmin(actor);
        return qualityRows(actor.tenantId(), callId, null, null, limit);
    }

    @Override public TenantPolicy policy(AuthPrincipal actor) {
        requireTenantAdmin(actor);
        return policyInternal(actor.tenantId());
    }

    @Override
    @Transactional
    public TenantPolicy updatePolicy(AuthPrincipal actor, boolean enabled, boolean mediaEnabled,
            String allowedMemberType, int maxConcurrentCalls, int ringTimeoutSeconds, int reconnectTimeoutSeconds,
            String confirmation, String requestId) {
        return updatePolicy(actor, enabled, mediaEnabled, true, false, true, true, allowedMemberType,
                maxConcurrentCalls, Math.min(5, maxConcurrentCalls), ringTimeoutSeconds, reconnectTimeoutSeconds,
                confirmation, requestId);
    }

    @Override
    @Transactional
    public TenantPolicy updatePolicy(AuthPrincipal actor, boolean enabled, boolean mediaEnabled,
            boolean audioEnabled, boolean videoEnabled, boolean qualityTelemetryEnabled,
            boolean weakNetworkAudioFirst, String allowedMemberType, int maxConcurrentCalls,
            int maxConcurrentVideoCalls, int ringTimeoutSeconds, int reconnectTimeoutSeconds,
            String confirmation, String requestId) {
        return updatePolicyInternal(actor, enabled, mediaEnabled, audioEnabled, videoEnabled,
                qualityTelemetryEnabled, weakNetworkAudioFirst, allowedMemberType, maxConcurrentCalls,
                maxConcurrentVideoCalls, ringTimeoutSeconds, reconnectTimeoutSeconds, null, confirmation, requestId);
    }

    @Override
    @Transactional
    public TenantPolicy updatePolicyWithReason(AuthPrincipal actor, boolean enabled, boolean mediaEnabled,
            boolean audioEnabled, boolean videoEnabled, boolean qualityTelemetryEnabled,
            boolean weakNetworkAudioFirst, String allowedMemberType, int maxConcurrentCalls,
            int maxConcurrentVideoCalls, int ringTimeoutSeconds, int reconnectTimeoutSeconds,
            String reason, String confirmation, String requestId) {
        if (reason == null || reason.trim().length() < 2 || reason.trim().length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "RTC_POLICY_REASON_REQUIRED: 需要填写变更原因");
        }
        return updatePolicyInternal(actor, enabled, mediaEnabled, audioEnabled, videoEnabled,
                qualityTelemetryEnabled, weakNetworkAudioFirst, allowedMemberType, maxConcurrentCalls,
                maxConcurrentVideoCalls, ringTimeoutSeconds, reconnectTimeoutSeconds, reason.trim(), confirmation,
                requestId);
    }

    @Override
    @Transactional
    public TenantPolicy updatePolicyWithReason(AuthPrincipal actor, boolean enabled, boolean mediaEnabled,
            boolean audioEnabled, boolean videoEnabled, boolean qualityTelemetryEnabled,
            boolean weakNetworkAudioFirst, String allowedMemberType, int maxConcurrentCalls,
            int maxConcurrentVideoCalls, int ringTimeoutSeconds, int reconnectTimeoutSeconds,
            String reason, String confirmation, String idempotencyKey, String requestId) {
        requireTenantAdmin(actor);
        String key = idempotencyKey == null ? "" : idempotencyKey.trim();
        if (key.isEmpty() || key.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "RTC_POLICY_IDEMPOTENCY_KEY_INVALID: 幂等键无效");
        }
        String fingerprint = policyFingerprint(enabled, mediaEnabled, audioEnabled, videoEnabled,
                qualityTelemetryEnabled, weakNetworkAudioFirst, allowedMemberType, maxConcurrentCalls,
                maxConcurrentVideoCalls, ringTimeoutSeconds, reconnectTimeoutSeconds, reason, confirmation);
        int inserted = jdbc.update("INSERT INTO rtc_tenant_policy_commands "
                + "(tenant_id,actor_user_id,idempotency_key,request_hash) VALUES (?,?,?,?) ON CONFLICT DO NOTHING",
                actor.tenantId(), actor.userId(), key, fingerprint);
        if (inserted == 0) {
            String existing = jdbc.queryForObject("SELECT request_hash FROM rtc_tenant_policy_commands "
                    + "WHERE tenant_id=? AND actor_user_id=? AND idempotency_key=?", String.class,
                    actor.tenantId(), actor.userId(), key);
            if (!fingerprint.equals(existing)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "RTC_POLICY_IDEMPOTENCY_KEY_REUSED: 幂等键已用于不同请求");
            }
            return policyInternal(actor.tenantId());
        }
        TenantPolicy updated = updatePolicyWithReason(actor, enabled, mediaEnabled, audioEnabled, videoEnabled,
                qualityTelemetryEnabled, weakNetworkAudioFirst, allowedMemberType, maxConcurrentCalls,
                maxConcurrentVideoCalls, ringTimeoutSeconds, reconnectTimeoutSeconds, reason, confirmation,
                requestId);
        jdbc.update("UPDATE rtc_tenant_policy_commands SET completed_at=CURRENT_TIMESTAMP "
                + "WHERE tenant_id=? AND actor_user_id=? AND idempotency_key=?", actor.tenantId(), actor.userId(), key);
        return updated;
    }

    private String policyFingerprint(boolean enabled, boolean mediaEnabled, boolean audioEnabled, boolean videoEnabled,
            boolean qualityTelemetryEnabled, boolean weakNetworkAudioFirst, String allowedMemberType,
            int maxConcurrentCalls, int maxConcurrentVideoCalls, int ringTimeoutSeconds, int reconnectTimeoutSeconds,
            String reason, String confirmation) {
        String value = String.join("|", Boolean.toString(enabled), Boolean.toString(mediaEnabled),
                Boolean.toString(audioEnabled), Boolean.toString(videoEnabled),
                Boolean.toString(qualityTelemetryEnabled), Boolean.toString(weakNetworkAudioFirst),
                String.valueOf(allowedMemberType), Integer.toString(maxConcurrentCalls),
                Integer.toString(maxConcurrentVideoCalls), Integer.toString(ringTimeoutSeconds),
                Integer.toString(reconnectTimeoutSeconds), String.valueOf(reason), String.valueOf(confirmation));
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private TenantPolicy updatePolicyInternal(AuthPrincipal actor, boolean enabled, boolean mediaEnabled,
            boolean audioEnabled, boolean videoEnabled, boolean qualityTelemetryEnabled,
            boolean weakNetworkAudioFirst, String allowedMemberType, int maxConcurrentCalls,
            int maxConcurrentVideoCalls, int ringTimeoutSeconds, int reconnectTimeoutSeconds,
            String reason, String confirmation, String requestId) {
        requireTenantAdmin(actor);
        if (!"CONFIRM_RTC_POLICY_CHANGE".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "RTC_CONFIRMATION_REQUIRED: 需要明确确认");
        }
        String allowed = allowedMemberType == null ? "" : allowedMemberType.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("INTERNAL_ONLY", "ALL_MEMBERS").contains(allowed)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "RTC_POLICY_INVALID: 允许范围无效");
        }
        if (maxConcurrentCalls < 1 || maxConcurrentCalls > 1000 || maxConcurrentVideoCalls < 1
                || maxConcurrentVideoCalls > 200 || maxConcurrentVideoCalls > maxConcurrentCalls || ringTimeoutSeconds < 10
                || ringTimeoutSeconds > 120 || reconnectTimeoutSeconds < 5 || reconnectTimeoutSeconds > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "RTC_POLICY_INVALID: 容量或超时超出范围");
        }
        jdbc.update("INSERT INTO rtc_tenant_policies (tenant_id,enabled,media_enabled,audio_enabled,video_enabled,"
                + "quality_telemetry_enabled,weak_network_audio_first,allowed_member_type,max_concurrent_calls,"
                + "max_concurrent_video_calls,ring_timeout_seconds,reconnect_timeout_seconds,updated_by,updated_at) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP) ON CONFLICT (tenant_id) DO UPDATE SET "
                + "enabled=EXCLUDED.enabled,media_enabled=EXCLUDED.media_enabled,"
                + "audio_enabled=EXCLUDED.audio_enabled,video_enabled=EXCLUDED.video_enabled,"
                + "quality_telemetry_enabled=EXCLUDED.quality_telemetry_enabled,"
                + "weak_network_audio_first=EXCLUDED.weak_network_audio_first,"
                + "allowed_member_type=EXCLUDED.allowed_member_type,max_concurrent_calls=EXCLUDED.max_concurrent_calls,"
                + "max_concurrent_video_calls=EXCLUDED.max_concurrent_video_calls,"
                + "ring_timeout_seconds=EXCLUDED.ring_timeout_seconds,"
                + "reconnect_timeout_seconds=EXCLUDED.reconnect_timeout_seconds,updated_by=EXCLUDED.updated_by,"
                + "updated_at=CURRENT_TIMESTAMP",
                actor.tenantId(), enabled, mediaEnabled, audioEnabled, videoEnabled, qualityTelemetryEnabled,
                weakNetworkAudioFirst, allowed, maxConcurrentCalls, maxConcurrentVideoCalls, ringTimeoutSeconds,
                reconnectTimeoutSeconds, actor.userId());
        Map<String, Object> policyAudit = new HashMap<>();
        policyAudit.put("enabled", enabled);
        policyAudit.put("mediaEnabled", mediaEnabled);
        policyAudit.put("audioEnabled", audioEnabled);
        policyAudit.put("videoEnabled", videoEnabled);
        policyAudit.put("qualityTelemetryEnabled", qualityTelemetryEnabled);
        policyAudit.put("weakNetworkAudioFirst", weakNetworkAudioFirst);
        policyAudit.put("allowedMemberType", allowed);
        policyAudit.put("maxConcurrentCalls", maxConcurrentCalls);
        policyAudit.put("maxConcurrentVideoCalls", maxConcurrentVideoCalls);
        policyAudit.put("ringTimeoutSeconds", ringTimeoutSeconds);
        policyAudit.put("reconnectTimeoutSeconds", reconnectTimeoutSeconds);
        if (reason != null) policyAudit.put("reason", reason);
        audit.append(actor, "RTC_POLICY_CHANGED", "RTC_POLICY", actor.tenantId().toString(), requestId, policyAudit);
        return policyInternal(actor.tenantId());
    }

    @Override public List<CallHistory> audit(AuthPrincipal actor, UUID userId, int limit) {
        requireTenantAdmin(actor);
        return histories(actor.tenantId(), userId, limit);
    }

    @Transactional
    Call transition(AuthPrincipal actor, Call current, long expectedVersion, String key, String command,
            Set<CallState> allowed, CallState next, String reason, String requestId) {
        requireDevice(actor);
        requireKey(key);
        Call duplicate = duplicate(actor, key);
        if (duplicate != null) return duplicate;
        Call locked = lock(actor, current.id());
        requireVersion(locked, expectedVersion);
        if (!allowed.contains(locked.state())) {
            throw conflict("RTC_STATE_CONFLICT: 当前状态为 " + locked.state().name());
        }
        long version = locked.version() + 1;
        long sequence = locked.sequence() + 1;
        Instant now = Instant.now();
        boolean terminal = TERMINAL.contains(next);
        UUID acceptedDevice = "ACCEPT".equals(command) ? actor.deviceId() : locked.acceptedDeviceId();
        Instant acceptedAt = "ACCEPT".equals(command) ? now : locked.acceptedAt();
        Instant connectedAt = next == CallState.CONNECTED && locked.connectedAt() == null ? now : locked.connectedAt();
        Instant expires = next == CallState.RECONNECTING
                ? now.plusSeconds(policyInternal(actor.tenantId()).reconnectTimeoutSeconds()) : locked.expiresAt();
        jdbc.update("UPDATE rtc_calls SET state=?,end_reason=?,version=?,last_event_sequence=?,"
                + "accepted_device_id=?,accepted_at=?,connected_at=?,ended_at=?,expires_at=?,"
                + "ringing_at=CASE WHEN ?='RINGING' THEN ? ELSE ringing_at END,updated_at=? "
                + "WHERE tenant_id=? AND id=?", next.name(), reason, version, sequence, acceptedDevice,
                timestamp(acceptedAt), timestamp(connectedAt), terminal ? Timestamp.from(now) : null,
                Timestamp.from(expires), next.name(), Timestamp.from(now), Timestamp.from(now), actor.tenantId(),
                locked.id());
        if ("ACCEPT".equals(command)) {
            jdbc.update("UPDATE rtc_call_participants SET state='JOINING',active_device_id=?,version=version+1,"
                    + "joined_at=?,updated_at=? WHERE tenant_id=? AND call_id=? AND user_id=?", actor.deviceId(),
                    Timestamp.from(now), Timestamp.from(now), actor.tenantId(), locked.id(), actor.userId());
        } else if (terminal) {
            jdbc.update("UPDATE rtc_call_participants SET state=CASE WHEN user_id=? AND ?='REJECTED' "
                    + "THEN 'REJECTED' ELSE 'LEFT' END,version=version+1,left_at=?,updated_at=? "
                    + "WHERE tenant_id=? AND call_id=?", actor.userId(), next.name(), Timestamp.from(now),
                    Timestamp.from(now), actor.tenantId(), locked.id());
        } else {
            String participantState = switch (next) {
                case RINGING -> "RINGING";
                case CONNECTING -> "JOINING";
                case CONNECTED -> "CONNECTED";
                case RECONNECTING -> "RECONNECTING";
                default -> null;
            };
            if (participantState != null) {
                jdbc.update("UPDATE rtc_call_participants SET state=?,version=version+1,updated_at=? "
                        + "WHERE tenant_id=? AND call_id=?", participantState, Timestamp.from(now), actor.tenantId(),
                        locked.id());
            }
        }
        Call result = getInternal(actor.tenantId(), locked.id());
        event(actor, result, "rtc.call." + next.name().toLowerCase(Locale.ROOT), requestId,
                reason == null ? Map.of() : Map.of("reason", reason));
        command(actor, result, key, command, expectedVersion);
        audit(actor, "RTC_CALL_" + next.name(), result, requestId);
        publish(result, "rtc.call." + next.name().toLowerCase(Locale.ROOT));
        return result;
    }

    private TenantPolicy requirePolicy(AuthPrincipal actor, boolean enabled) {
        TenantPolicy policy = policyInternal(actor.tenantId());
        if (enabled && !policy.enabled()) throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "RTC_FEATURE_DISABLED: 企业未启用语音通话");
        return policy;
    }

    private TenantPolicy policyInternal(UUID tenantId) {
        return jdbc.query("SELECT enabled,media_enabled,audio_enabled,video_enabled,quality_telemetry_enabled,"
                + "weak_network_audio_first,allowed_member_type,max_concurrent_calls,max_concurrent_video_calls,"
                + "ring_timeout_seconds,reconnect_timeout_seconds,updated_at FROM rtc_tenant_policies "
                + "WHERE tenant_id=?", (rs, row) -> new TenantPolicy(rs.getBoolean("enabled"),
                rs.getBoolean("media_enabled"), rs.getBoolean("audio_enabled"), rs.getBoolean("video_enabled"),
                rs.getBoolean("quality_telemetry_enabled"), rs.getBoolean("weak_network_audio_first"),
                rs.getString("allowed_member_type"), rs.getInt("max_concurrent_calls"),
                rs.getInt("max_concurrent_video_calls"), rs.getInt("ring_timeout_seconds"),
                rs.getInt("reconnect_timeout_seconds"), rs.getTimestamp("updated_at").toInstant()), tenantId)
                .stream().findFirst().orElse(new TenantPolicy(false, false, true, false, true, true,
                        "INTERNAL_ONLY", 20, 5, 45, 20,
                        Instant.EPOCH));
    }

    private Map<String, Object> requireConversation(AuthPrincipal actor, UUID conversationId) {
        return jdbc.queryForList("SELECT c.participant_low_id,c.participant_high_id FROM direct_conversations c "
                + "JOIN direct_conversation_members m ON m.tenant_id=c.tenant_id AND m.conversation_id=c.id "
                + "WHERE c.tenant_id=? AND c.id=? AND m.user_id=?", actor.tenantId(), conversationId,
                actor.userId()).stream().findFirst().orElseThrow(() -> notFound("RTC_CALL_NOT_FOUND: 单聊会话不存在"));
    }

    private Call requireParticipant(AuthPrincipal actor, UUID callId) {
        requireDevice(actor);
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM rtc_call_participants WHERE tenant_id=? "
                + "AND call_id=? AND user_id=?", Integer.class, actor.tenantId(), callId, actor.userId());
        if (count == null || count == 0) throw notFound("RTC_CALL_NOT_FOUND: 通话不存在");
        return getInternal(actor.tenantId(), callId);
    }

    private Call lock(AuthPrincipal actor, UUID callId) {
        requireParticipant(actor, callId);
        return jdbc.query("SELECT * FROM rtc_calls WHERE tenant_id=? AND id=? FOR UPDATE",
                (rs, row) -> call(rs), actor.tenantId(), callId).stream().findFirst()
                .orElseThrow(() -> notFound("RTC_CALL_NOT_FOUND: 通话不存在"));
    }

    private Call getInternal(UUID tenantId, UUID callId) {
        return jdbc.query("SELECT * FROM rtc_calls WHERE tenant_id=? AND id=?", (rs, row) -> call(rs), tenantId,
                callId).stream().findFirst().orElseThrow(() -> notFound("RTC_CALL_NOT_FOUND: 通话不存在"));
    }

    private Call call(ResultSet rs) throws SQLException {
        return new Call(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getObject("conversation_id", UUID.class), rs.getObject("initiator_user_id", UUID.class),
                rs.getObject("callee_user_id", UUID.class), rs.getObject("initiator_device_id", UUID.class),
                rs.getObject("accepted_device_id", UUID.class), MediaKind.valueOf(rs.getString("media_kind")),
                CallState.valueOf(rs.getString("state")),
                rs.getString("end_reason"), rs.getLong("version"), rs.getLong("last_event_sequence"),
                instant(rs, "created_at"), instant(rs, "ringing_at"), instant(rs, "accepted_at"),
                instant(rs, "connected_at"), instant(rs, "ended_at"), instant(rs, "expires_at"));
    }

    private List<CallHistory> histories(UUID tenantId, UUID userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        String filter = userId == null ? "" : " AND (initiator_user_id=? OR callee_user_id=?)";
        Object[] args = userId == null ? new Object[] {tenantId, safeLimit}
                : new Object[] {tenantId, userId, userId, safeLimit};
        return jdbc.query("SELECT id,conversation_id,initiator_user_id,callee_user_id,state,end_reason,version,"
                + "created_at,connected_at,ended_at FROM rtc_calls WHERE tenant_id=?" + filter
                + " ORDER BY created_at DESC LIMIT ?", (rs, row) -> new CallHistory(rs.getObject("id", UUID.class),
                rs.getObject("conversation_id", UUID.class), rs.getObject("initiator_user_id", UUID.class),
                rs.getObject("callee_user_id", UUID.class), CallState.valueOf(rs.getString("state")),
                rs.getString("end_reason"), rs.getLong("version"), instant(rs, "created_at"),
                instant(rs, "connected_at"), instant(rs, "ended_at")), args);
    }

    private boolean online(UUID tenantId, UUID userId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions s JOIN account_devices d "
                + "ON d.tenant_id=s.tenant_id AND d.id=s.device_id WHERE s.tenant_id=? AND s.user_id=? "
                + "AND s.revoked_at IS NULL AND s.access_expires_at>CURRENT_TIMESTAMP AND d.disabled_at IS NULL "
                + "AND d.trust_status='TRUSTED'", Integer.class, tenantId, userId);
        return count != null && count > 0;
    }

    private boolean busy(UUID tenantId, UUID userId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM rtc_calls WHERE tenant_id=? "
                + "AND (initiator_user_id=? OR callee_user_id=?) "
                + "AND state IN ('INVITING','RINGING','CONNECTING','CONNECTED','RECONNECTING')", Integer.class,
                tenantId, userId, userId);
        return count != null && count > 0;
    }

    private void requireCallableMember(UUID tenantId, UUID userId, String allowedMemberType) {
        List<String> types = jdbc.queryForList("SELECT member_type FROM identity_user_projection "
                + "WHERE tenant_id=? AND id=? AND status='ACTIVE'", String.class, tenantId, userId);
        if (types.isEmpty()) throw notFound("RTC_MEMBER_NOT_FOUND: 租户内成员不存在");
        if ("INTERNAL_ONLY".equals(allowedMemberType) && !"INTERNAL".equals(types.getFirst())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "RTC_MEMBER_SCOPE_DENIED: 当前范围仅允许内部成员");
        }
    }

    private void requireContactAllowed(UUID tenantId, UUID actor, UUID peer) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM contact_preferences WHERE tenant_id=? "
                + "AND blocked=TRUE AND ((owner_user_id=? AND contact_user_id=?) OR "
                + "(owner_user_id=? AND contact_user_id=?))", Integer.class, tenantId, actor, peer, peer, actor);
        if (count != null && count > 0) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "RTC_CONTACT_BLOCKED: 联系关系已被拉黑");
        }
    }

    private void event(AuthPrincipal actor, Call call, String type, String requestId, Map<String, Object> payload) {
        jdbc.update("INSERT INTO rtc_call_events (id,tenant_id,call_id,sequence,call_version,event_type,"
                + "actor_user_id,actor_device_id,payload_json,occurred_at,expires_at,request_id) "
                + "VALUES (?,?,?,?,?,?,?,?,?::jsonb,CURRENT_TIMESTAMP,?,?)", UUID.randomUUID(), actor.tenantId(),
                call.id(), call.sequence(), call.version(), type, actor.userId(), actor.deviceId(), json(payload),
                Timestamp.from(Instant.now().plus(Duration.ofDays(7))), requestId);
    }

    private void command(AuthPrincipal actor, Call call, String key, String command, Long expectedVersion) {
        jdbc.update("INSERT INTO rtc_call_commands (id,tenant_id,call_id,actor_user_id,actor_device_id,"
                + "idempotency_key,command_type,expected_version,resulting_version,response_json) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?::jsonb)", UUID.randomUUID(), actor.tenantId(), call.id(),
                actor.userId(), actor.deviceId(), key, command, expectedVersion, call.version(), json(call));
    }

    private Call duplicate(AuthPrincipal actor, String key) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT call_id FROM rtc_call_commands "
                + "WHERE tenant_id=? AND actor_user_id=? AND idempotency_key=?", actor.tenantId(), actor.userId(), key);
        return rows.isEmpty() ? null : getInternal(actor.tenantId(), (UUID) rows.getFirst().get("call_id"));
    }

    private void publish(Call call, String type) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("contractVersion", "rtc.signaling.v1");
        payload.put("callId", call.id());
        payload.put("conversationId", call.conversationId());
        payload.put("state", call.state().name());
        payload.put("mediaKind", call.mediaKind().name());
        payload.put("version", call.version());
        payload.put("sequence", call.sequence());
        payload.put("initiatorUserId", call.initiatorUserId());
        payload.put("calleeUserId", call.calleeUserId());
        payload.put("expiresAt", call.expiresAt());
        if (call.endReason() != null) payload.put("endReason", call.endReason());
        for (UUID userId : List.of(call.initiatorUserId(), call.calleeUserId())) {
            realtime.publish(call.tenantId(), userId, type, payload,
                    "rtc.call:" + call.id() + ":" + call.version() + ":" + userId);
        }
    }

    private void audit(AuthPrincipal actor, String type, Call call, String requestId) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("state", call.state().name());
        metadata.put("mediaKind", call.mediaKind().name());
        metadata.put("version", call.version());
        metadata.put("conversationId", call.conversationId().toString());
        if (call.endReason() != null) metadata.put("endReason", call.endReason());
        audit.append(actor, type, "RTC_CALL", call.id().toString(), requestId, metadata);
    }

    private SignalingEnvelope envelope(UUID id, Call call, long sequence, String key, SignalType type, UUID actor,
            Instant occurredAt, Instant expiresAt, Map<String, Object> payload) {
        return new SignalingEnvelope("rtc.signaling.v1", id, call.id(), sequence, key, type.name(), actor,
                occurredAt, expiresAt, payload);
    }

    private UUID peer(Call call, UUID userId) {
        return userId.equals(call.initiatorUserId()) ? call.calleeUserId() : call.initiatorUserId();
    }

    private void requireAcceptedDevice(AuthPrincipal actor, Call call) {
        if (actor.userId().equals(call.calleeUserId()) && call.acceptedDeviceId() != null
                && !actor.deviceId().equals(call.acceptedDeviceId())) {
            throw conflict("RTC_ANSWERED_ELSEWHERE: 已由其他设备处理");
        }
    }

    private void requireDevice(AuthPrincipal actor) {
        if (actor.deviceId() == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "RTC_DEVICE_REQUIRED: 通话必须绑定可信设备");
        }
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM account_devices WHERE tenant_id=? AND user_id=? "
                + "AND id=? AND disabled_at IS NULL AND trust_status='TRUSTED'", Integer.class, actor.tenantId(),
                actor.userId(), actor.deviceId());
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "RTC_DEVICE_DENIED: 设备不可用于通话");
        }
    }

    private void requireTenantAdmin(AuthPrincipal actor) {
        if (!actor.isTenantAdmin()) throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "RTC_ADMIN_REQUIRED: 需要企业管理员权限");
    }

    private void requireVersion(Call call, long expected) {
        if (expected != call.version()) throw conflict("RTC_VERSION_CONFLICT: 当前版本为 " + call.version());
    }

    private void requireUser(AuthPrincipal actor, UUID userId, String message) {
        if (!actor.userId().equals(userId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, message);
    }

    private void requireKey(String key) {
        if (key == null || key.isBlank() || key.length() > 120) throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "RTC_IDEMPOTENCY_KEY_INVALID: 幂等键无效");
    }

    private String cleanReason(String reason) {
        String value = reason == null ? "" : reason.trim().toUpperCase(Locale.ROOT);
        if (value.isBlank() || value.length() > 120) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "RTC_REASON_INVALID: 原因无效");
        return value;
    }

    private String cleanOptional(String value, int max) {
        if (value == null || value.isBlank()) return null;
        String clean = value.trim().toUpperCase(Locale.ROOT);
        if (clean.length() > max || !clean.matches("[A-Z0-9_\\-]+")) throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "RTC_QUALITY_CODE_INVALID: 遥测代码无效");
        return clean;
    }

    private List<QualitySample> qualityRows(UUID tenantId, UUID callId, UUID actorUserId, String key, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 500));
        StringBuilder sql = new StringBuilder("SELECT id,call_id,actor_user_id,phase,network_type,quality_level,"
                + "rtt_ms,jitter_ms,packet_loss_percent,bitrate_kbps,frame_rate,degradation_reason,failure_code,"
                + "sampled_at FROM rtc_quality_samples WHERE tenant_id=?");
        java.util.ArrayList<Object> args = new java.util.ArrayList<>();
        args.add(tenantId);
        if (callId != null) { sql.append(" AND call_id=?"); args.add(callId); }
        if (actorUserId != null) { sql.append(" AND actor_user_id=?"); args.add(actorUserId); }
        if (key != null) { sql.append(" AND idempotency_key=?"); args.add(key); }
        sql.append(" ORDER BY sampled_at DESC LIMIT ?"); args.add(safeLimit);
        return jdbc.query(sql.toString(), (rs, row) -> new QualitySample(rs.getObject("id", UUID.class),
                rs.getObject("call_id", UUID.class), rs.getObject("actor_user_id", UUID.class),
                rs.getString("phase"), NetworkType.valueOf(rs.getString("network_type")),
                QualityLevel.valueOf(rs.getString("quality_level")), (Integer) rs.getObject("rtt_ms"),
                (Integer) rs.getObject("jitter_ms"), rs.getBigDecimal("packet_loss_percent"),
                (Integer) rs.getObject("bitrate_kbps"), (Integer) rs.getObject("frame_rate"),
                rs.getString("degradation_reason"), rs.getString("failure_code"),
                rs.getTimestamp("sampled_at").toInstant()), args.toArray());
    }

    private String json(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (JacksonException exception) { throw new IllegalArgumentException("RTC 数据无法序列化", exception); }
    }

    private Map<String, Object> readMap(Object value) {
        try { return objectMapper.readValue(String.valueOf(value), new TypeReference<Map<String, Object>>() { }); }
        catch (JacksonException exception) { throw new IllegalStateException("RTC 信令数据损坏", exception); }
    }

    private Instant instant(ResultSet rs, String name) throws SQLException {
        Timestamp value = rs.getTimestamp(name);
        return value == null ? null : value.toInstant();
    }

    private Timestamp timestamp(Instant value) { return value == null ? null : Timestamp.from(value); }
    private ResponseStatusException notFound(String message) { return new ResponseStatusException(HttpStatus.NOT_FOUND, message); }
    private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
    private ResponseStatusException unavailable(String message) { return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, message); }
}
