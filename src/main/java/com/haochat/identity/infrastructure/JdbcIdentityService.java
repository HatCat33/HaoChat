package com.haochat.identity.infrastructure;


import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import com.haochat.identity.*;
import com.haochat.identity.api.DeviceChallengeDelivery;
import com.haochat.identity.api.VerificationCodeDelivery;
import com.haochat.shared.audit.AuditLogPort;
import com.haochat.shared.audit.AuditLogPort.AuditEntry;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JdbcIdentityService extends IdentityService {

    private static final Duration ACCESS_LIFETIME = Duration.ofMinutes(30);
    private static final Duration REFRESH_LIFETIME = Duration.ofDays(14);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final DeviceChallengeDelivery challengeDelivery;
    private final VerificationCodeDelivery verificationDelivery;
    private final AuditLogPort auditLog;

    public JdbcIdentityService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder, ApplicationEventPublisher eventPublisher,
            DeviceChallengeDelivery challengeDelivery, VerificationCodeDelivery verificationDelivery,
            AuditLogPort auditLog) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
        this.challengeDelivery = challengeDelivery;
        this.verificationDelivery = verificationDelivery;
        this.auditLog = auditLog;
    }

    @Autowired
    public JdbcIdentityService(IdentityPersistence persistence, PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher, DeviceChallengeDelivery challengeDelivery,
            VerificationCodeDelivery verificationDelivery, AuditLogPort auditLog) {
        this(persistence.jdbc(), passwordEncoder, eventPublisher, challengeDelivery, verificationDelivery, auditLog);
    }

    @Transactional
    public BootstrapResult bootstrap(String tenantCode, String tenantName, String username, String displayName,
            String password, String requestId) {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_code, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                tenantId, tenantCode, tenantName);
        jdbc.update("INSERT INTO tenant_login_policies (tenant_id) VALUES (?)", tenantId);
        jdbc.update("""
                INSERT INTO users (id, tenant_id, username, display_name, password_hash, status, role)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'TENANT_ADMIN')
                """, userId, tenantId, username, displayName, passwordEncoder.encode(password));
        audit(tenantId, userId, "TENANT_BOOTSTRAPPED", "TENANT", tenantId.toString(), requestId);
        return new BootstrapResult(tenantId, userId);
    }

    public LoginResult login(String tenantCode, String username, String password, String requestId) {
        return login(tenantCode, username, password, DeviceDescriptor.compatible(), requestId);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public LoginResult login(String tenantCode, String username, String password, DeviceDescriptor requestedDevice,
            String requestId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT t.id tenant_id, t.status tenant_status, u.id user_id, u.display_name, u.password_hash,
                       u.status user_status, u.role, p.password_enabled
                FROM tenants t JOIN users u ON u.tenant_id = t.id
                JOIN tenant_login_policies p ON p.tenant_id = t.id
                WHERE t.tenant_code = ? AND u.username = ?
                """, tenantCode, username);
        if (rows.isEmpty()) {
            registerFailure(tenantCode, username);
            audit(null, null, "LOGIN_FAILED", "USER", username, requestId);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号或密码错误");
        }
        Map<String, Object> row = rows.getFirst();
        if (!Boolean.TRUE.equals(row.get("password_enabled"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前企业未启用密码登录");
        }
        if (isLocked(tenantCode, username)) {
            audit((UUID) row.get("tenant_id"), (UUID) row.get("user_id"), "LOGIN_BLOCKED", "USER", username, requestId);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "登录失败次数过多，请稍后再试");
        }
        if (!"ACTIVE".equals(row.get("tenant_status")) || !"ACTIVE".equals(row.get("user_status"))
                || !passwordEncoder.matches(password, (String) row.get("password_hash"))) {
            UUID tenantId = (UUID) row.get("tenant_id");
            registerFailure(tenantCode, username);
            audit(tenantId, (UUID) row.get("user_id"), "LOGIN_FAILED", "USER", username, requestId);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号或密码错误");
        }
        UUID tenantId = (UUID) row.get("tenant_id");
        UUID userId = (UUID) row.get("user_id");
        DeviceDescriptor device = requestedDevice == null ? DeviceDescriptor.compatible() : requestedDevice.validated();
        UUID deviceId = resolveLoginDevice(tenantId, userId, device, requestId);
        jdbc.update("DELETE FROM login_attempts WHERE tenant_code = ? AND username = ?", tenantCode, username);
        TokenPair tokens = issueTokens(tenantId, userId, deviceId);
        audit(tenantId, userId, deviceId, tokens.sessionId(), "LOGIN_SUCCEEDED", "USER", userId.toString(), requestId);
        return new LoginResult(tenantId, userId, (String) row.get("display_name"), (String) row.get("role"), tokens);
    }

    @Transactional
    public LoginResult refresh(String refreshToken, String requestId) {
        String hash = TokenHasher.sha256(refreshToken);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT s.id session_id, s.tenant_id, s.user_id, s.device_id, u.display_name, u.role
                FROM auth_sessions s JOIN users u ON u.id = s.user_id JOIN tenants t ON t.id = s.tenant_id
                JOIN account_devices d ON d.id = s.device_id AND d.tenant_id = s.tenant_id
                WHERE s.refresh_token_hash = ? AND s.revoked_at IS NULL AND s.refresh_expires_at > CURRENT_TIMESTAMP
                  AND u.status = 'ACTIVE' AND t.status = 'ACTIVE' AND d.trust_status = 'TRUSTED'
                """, hash);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "刷新令牌无效或已过期");
        }
        Map<String, Object> row = rows.getFirst();
        UUID replacedSessionId = (UUID) row.get("session_id");
        jdbc.update("UPDATE auth_sessions SET revoked_at = CURRENT_TIMESTAMP WHERE refresh_token_hash = ?", hash);
        UUID deviceId = (UUID) row.get("device_id");
        jdbc.update("DELETE FROM realtime_connection_tickets WHERE session_id = ?", replacedSessionId);
        eventPublisher.publishEvent(new UserAccessRevokedEvent((UUID) row.get("tenant_id"),
                (UUID) row.get("user_id"), deviceId, replacedSessionId));
        TokenPair tokens = issueTokens((UUID) row.get("tenant_id"), (UUID) row.get("user_id"), deviceId);
        jdbc.update("UPDATE account_devices SET last_active_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                deviceId);
        audit((UUID) row.get("tenant_id"), (UUID) row.get("user_id"), deviceId, tokens.sessionId(),
                "TOKEN_REFRESHED", "USER", row.get("user_id").toString(), requestId);
        return new LoginResult((UUID) row.get("tenant_id"), (UUID) row.get("user_id"),
                (String) row.get("display_name"), (String) row.get("role"), tokens);
    }

    @Transactional
    public void logout(AuthPrincipal principal, String accessToken, String requestId) {
        jdbc.update("UPDATE auth_sessions SET revoked_at = CURRENT_TIMESTAMP WHERE access_token_hash = ? AND user_id = ?",
                TokenHasher.sha256(accessToken), principal.userId());
        jdbc.update("DELETE FROM realtime_connection_tickets WHERE session_id = ?", principal.sessionId());
        audit(principal.tenantId(), principal.userId(), principal.deviceId(), principal.sessionId(), "LOGOUT", "USER",
                principal.userId().toString(), requestId);
        eventPublisher.publishEvent(new UserAccessRevokedEvent(principal.tenantId(), principal.userId(),
                principal.deviceId(), principal.sessionId()));
    }

    @Transactional
    public UserResult createUser(AuthPrincipal actor, String username, String displayName, String password,
            String requestId) {
        UUID userId = UUID.randomUUID();
        String invitationToken = randomToken();
        try {
            jdbc.update("""
                    INSERT INTO users (id, tenant_id, username, display_name, password_hash, status, role)
                    VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'MEMBER')
                    """, userId, actor.tenantId(), username, displayName, passwordEncoder.encode(password));
            jdbc.update("""
                    INSERT INTO invitations (id, tenant_id, username, display_name, invite_token_hash,
                                             expires_at, accepted_at, created_by)
                    VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP + INTERVAL '7 days', CURRENT_TIMESTAMP, ?)
                    """, UUID.randomUUID(), actor.tenantId(), username, displayName,
                    TokenHasher.sha256(invitationToken), actor.userId());
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "租户内账号已存在");
        }
        audit(actor, "USER_CREATED", "USER", userId.toString(), requestId);
        return new UserResult(userId, actor.tenantId(), username, displayName, "ACTIVE", "MEMBER");
    }

    public UserResult me(AuthPrincipal principal) {
        return jdbc.queryForObject("""
                SELECT u.id, u.tenant_id, u.username, u.display_name, u.status, u.role,
                       t.tenant_code, t.name tenant_name, d.id device_id, d.display_name device_name,
                       d.platform device_platform
                FROM users u JOIN tenants t ON t.id = u.tenant_id
                LEFT JOIN account_devices d ON d.id = ? AND d.tenant_id = u.tenant_id
                WHERE u.id = ? AND u.tenant_id = ?
                """, (rs, row) -> new UserResult(rs.getObject("id", UUID.class),
                        rs.getObject("tenant_id", UUID.class), rs.getString("username"),
                        rs.getString("display_name"), rs.getString("status"), rs.getString("role"),
                        rs.getString("tenant_code"), rs.getString("tenant_name"),
                        rs.getObject("device_id", UUID.class), rs.getString("device_name"),
                        rs.getString("device_platform")), principal.deviceId(), principal.userId(), principal.tenantId());
    }

    public List<LifecycleUser> lifecycleUsers(AuthPrincipal actor) {
        requireTenantAdmin(actor);
        return jdbc.query("""
                SELECT id, username, display_name, status, role, updated_at
                FROM users WHERE tenant_id = ? ORDER BY display_name, username, id
                """, (rs, row) -> new LifecycleUser(rs.getObject("id", UUID.class), rs.getString("username"),
                        rs.getString("display_name"), rs.getString("status"), rs.getString("role"),
                        rs.getTimestamp("updated_at").toInstant()), actor.tenantId());
    }

    @Transactional
    public LifecycleUser changeTenantRole(AuthPrincipal actor, UUID userId, String role, String confirmation,
            String requestId) {
        requireTenantAdmin(actor);
        if (actor.userId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "不能变更自己的企业管理员角色");
        }
        String targetRole = role == null ? "" : role.toUpperCase(java.util.Locale.ROOT);
        if (!List.of("TENANT_ADMIN", "MEMBER").contains(targetRole)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不支持的企业角色");
        }
        String expected = "TENANT_ADMIN".equals(targetRole) ? "GRANT_TENANT_ADMIN" : "REVOKE_TENANT_ADMIN";
        if (!expected.equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "确认词必须为 " + expected);
        }
        int changed = jdbc.update("""
                UPDATE users SET role = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'
                """, targetRole, userId, actor.tenantId());
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "租户内在职用户不存在");
        }
        revokeUserAccess(actor.tenantId(), userId);
        audit(actor, "TENANT_ADMIN".equals(targetRole) ?
                "TENANT_ADMIN_GRANTED" : "TENANT_ADMIN_REVOKED", "USER", userId.toString(), requestId);
        return lifecycleUser(actor.tenantId(), userId);
    }

    @Transactional
    public LifecycleUser changeLifecycle(AuthPrincipal actor, UUID userId, String action, String reason,
            String confirmation, String requestId) {
        return changeLifecycle(actor, userId, action, reason, confirmation, null, requestId);
    }

    @Override
    @Transactional
    public LifecycleUser changeLifecycle(AuthPrincipal actor, UUID userId, String action, String reason,
            String confirmation, String idempotencyKey, String requestId) {
        requireTenantAdmin(actor);
        if (actor.userId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "不能变更自己的账号状态");
        }
        String cleanReason = validatedReason(reason);
        LifecycleAction transition = LifecycleAction.from(action);
        if (!transition.confirmation().equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "确认词必须为 " + transition.confirmation());
        }
        String commandKey = idempotencyKey == null ? null : idempotencyKey.trim();
        String commandHash = TokenHasher.sha256(userId + "|" + transition.name() + "|" + cleanReason + "|" + confirmation);
        if (commandKey != null) {
            if (commandKey.isEmpty() || commandKey.length() > 120) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "IDENTITY_IDEMPOTENCY_KEY_INVALID: 幂等键无效");
            }
            int inserted = jdbc.update("INSERT INTO identity_lifecycle_commands "
                    + "(tenant_id,actor_user_id,idempotency_key,target_user_id,request_hash,action) "
                    + "VALUES (?,?,?,?,?,?) ON CONFLICT DO NOTHING", actor.tenantId(), actor.userId(), commandKey,
                    userId, commandHash, transition.name());
            if (inserted == 0) {
                Map<String, Object> existing = jdbc.queryForMap("SELECT target_user_id,request_hash "
                        + "FROM identity_lifecycle_commands WHERE tenant_id=? AND actor_user_id=? AND idempotency_key=?",
                        actor.tenantId(), actor.userId(), commandKey);
                if (!userId.equals(existing.get("target_user_id")) || !commandHash.equals(existing.get("request_hash"))) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "IDENTITY_IDEMPOTENCY_KEY_REUSED: 幂等键已用于不同请求");
                }
                return lifecycleUser(actor.tenantId(), userId);
            }
        }
        List<String> statuses = jdbc.query("SELECT status FROM users WHERE id = ? AND tenant_id = ? FOR UPDATE",
                (rs, row) -> rs.getString(1), userId, actor.tenantId());
        if (statuses.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "租户内用户不存在");
        }
        String current = statuses.getFirst();
        if (List.of("LEFT", "TERMINATED").contains(current) && !current.equals(transition.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "已注销或离职账号不能恢复登录");
        }
        if ("ACTIVE".equals(transition.status()) && "ACTIVE".equals(current)) {
            if (commandKey != null) {
                jdbc.update("UPDATE identity_lifecycle_commands SET resulting_status=?,completed_at=CURRENT_TIMESTAMP "
                        + "WHERE tenant_id=? AND actor_user_id=? AND idempotency_key=?", current,
                        actor.tenantId(), actor.userId(), commandKey);
            }
            return lifecycleUser(actor.tenantId(), userId);
        }
        jdbc.update("UPDATE users SET status = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ? AND tenant_id = ?",
                transition.status(), userId, actor.tenantId());
        revokeUserAccess(actor.tenantId(), userId);
        auditWithReason(actor, transition.eventType(), "USER", userId.toString(), requestId, cleanReason);
        if (commandKey != null) {
            jdbc.update("UPDATE identity_lifecycle_commands SET resulting_status=?,completed_at=CURRENT_TIMESTAMP "
                    + "WHERE tenant_id=? AND actor_user_id=? AND idempotency_key=?", transition.status(),
                    actor.tenantId(), actor.userId(), commandKey);
        }
        return lifecycleUser(actor.tenantId(), userId);
    }

    @Transactional
    public HandoffResult requestHandoff(AuthPrincipal actor, UUID departingUserId, UUID recipientUserId,
            String reason, String confirmation, String requestId) {
        requireTenantAdmin(actor);
        if (!"REQUEST_HANDOFF".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "确认词必须为 REQUEST_HANDOFF");
        }
        if (departingUserId.equals(recipientUserId) || actor.userId().equals(departingUserId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "离职账号和接收人必须不同且不能是当前管理员");
        }
        String cleanReason = validatedReason(reason);
        Map<UUID, String> statuses = jdbc.query("""
                SELECT id, status FROM users WHERE tenant_id = ? AND id IN (?, ?)
                """, rs -> {
                    Map<UUID, String> result = new java.util.HashMap<>();
                    while (rs.next()) result.put(rs.getObject("id", UUID.class), rs.getString("status"));
                    return result;
                }, actor.tenantId(), departingUserId, recipientUserId);
        if (statuses.size() != 2) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "租户内用户不存在");
        }
        if (!"ACTIVE".equals(statuses.get(departingUserId)) || !"ACTIVE".equals(statuses.get(recipientUserId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "离职账号和接收人都必须是在职状态");
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO account_handoffs
                        (id, tenant_id, departing_user_id, recipient_user_id, requested_by, reason)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, id, actor.tenantId(), departingUserId, recipientUserId, actor.userId(), cleanReason);
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该账号已有待批准的离职交接");
        }
        auditWithReason(actor, "ACCOUNT_HANDOFF_REQUESTED", "ACCOUNT_HANDOFF", id.toString(), requestId, cleanReason);
        return handoff(actor.tenantId(), id);
    }

    public List<HandoffResult> handoffs(AuthPrincipal actor) {
        requireTenantAdmin(actor);
        return jdbc.query(handoffSelect() + " WHERE h.tenant_id = ? ORDER BY h.requested_at DESC, h.id",
                handoffMapper(), actor.tenantId());
    }

    @Transactional
    public HandoffResult approveHandoff(AuthPrincipal actor, UUID handoffId, String confirmation, String requestId) {
        requireTenantAdmin(actor);
        if (!"APPROVE_HANDOFF".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "确认词必须为 APPROVE_HANDOFF");
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT departing_user_id, recipient_user_id, requested_by, status
                FROM account_handoffs WHERE id = ? AND tenant_id = ? FOR UPDATE
                """, handoffId, actor.tenantId());
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "离职交接不存在");
        }
        Map<String, Object> row = rows.getFirst();
        if (actor.userId().equals(row.get("requested_by"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "申请人不能批准自己的离职交接");
        }
        if ("APPROVED".equals(row.get("status"))) {
            return handoff(actor.tenantId(), handoffId);
        }
        if (!"PENDING".equals(row.get("status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "离职交接当前不能批准");
        }
        UUID departingUserId = (UUID) row.get("departing_user_id");
        UUID recipientUserId = (UUID) row.get("recipient_user_id");
        Integer activeCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM users WHERE tenant_id = ? AND status = 'ACTIVE' AND id IN (?, ?)
                """, Integer.class, actor.tenantId(), departingUserId, recipientUserId);
        if (activeCount == null || activeCount != 2) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "离职账号或接收人已不在职");
        }
        jdbc.update("""
                UPDATE account_handoffs SET status = 'APPROVED', approved_by = ?, approved_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """, actor.userId(), handoffId);
        jdbc.update("UPDATE users SET status = 'LEFT', updated_at = CURRENT_TIMESTAMP WHERE id = ? AND tenant_id = ?",
                departingUserId, actor.tenantId());
        revokeUserAccess(actor.tenantId(), departingUserId);
        audit(actor, "ACCOUNT_HANDOFF_APPROVED", "ACCOUNT_HANDOFF", handoffId.toString(), requestId);
        return handoff(actor.tenantId(), handoffId);
    }

    public List<DeviceResult> devices(AuthPrincipal actor, String accessToken) {
        String accessHash = TokenHasher.sha256(accessToken == null ? "" : accessToken);
        return jdbc.query("""
                SELECT d.id, d.display_name, d.platform, d.trust_status, d.risk_status, d.first_seen_at,
                       d.last_active_at, EXISTS(SELECT 1 FROM auth_sessions s
                           WHERE s.device_id = d.id AND s.access_token_hash = ? AND s.revoked_at IS NULL) current_device,
                       (SELECT COUNT(*) FROM auth_sessions s WHERE s.device_id = d.id AND s.revoked_at IS NULL
                           AND s.refresh_expires_at > CURRENT_TIMESTAMP) active_session_count
                FROM account_devices d
                WHERE d.tenant_id = ? AND d.user_id = ?
                ORDER BY d.last_active_at DESC, d.id
                """, (rs, row) -> new DeviceResult(rs.getObject("id", UUID.class), rs.getString("display_name"),
                        rs.getString("platform"), rs.getString("trust_status"), rs.getString("risk_status"),
                        rs.getTimestamp("first_seen_at").toInstant(), rs.getTimestamp("last_active_at").toInstant(),
                        rs.getBoolean("current_device"), rs.getInt("active_session_count")), accessHash,
                        actor.tenantId(), actor.userId());
    }

    @Transactional
    public void revokeDeviceSessions(AuthPrincipal actor, UUID deviceId, String confirmation, String requestId) {
        DeviceOwner device = requireOwnDevice(actor, deviceId);
        if (!"REMOTE_LOGOUT".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "确认词必须为 REMOTE_LOGOUT");
        }
        jdbc.update("UPDATE auth_sessions SET revoked_at = CURRENT_TIMESTAMP WHERE tenant_id = ? AND user_id = ? "
                + "AND device_id = ? AND revoked_at IS NULL", actor.tenantId(), actor.userId(), device.id());
        jdbc.update("DELETE FROM realtime_connection_tickets WHERE tenant_id = ? AND user_id = ? AND device_id = ?",
                actor.tenantId(), actor.userId(), device.id());
        audit(actor.tenantId(), actor.userId(), actor.deviceId(), actor.sessionId(), "DEVICE_REMOTE_LOGOUT", "DEVICE",
                device.id().toString(), requestId);
        eventPublisher.publishEvent(new UserAccessRevokedEvent(actor.tenantId(), actor.userId(), device.id()));
    }

    @Transactional
    public void changeDeviceStatus(AuthPrincipal actor, UUID deviceId, boolean disabled, String confirmation,
            String requestId) {
        DeviceOwner device = requireOwnDevice(actor, deviceId);
        String expected = disabled ? "DISABLE_DEVICE" : "RESTORE_DEVICE";
        if (!expected.equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "确认词必须为 " + expected);
        }
        jdbc.update("""
                UPDATE account_devices SET trust_status = ?, risk_status = ?, disabled_at = ?,
                    updated_at = CURRENT_TIMESTAMP WHERE id = ? AND tenant_id = ? AND user_id = ?
                """, disabled ? "DISABLED" : "TRUSTED", disabled ? "DISABLED" : "NORMAL",
                disabled ? Timestamp.from(Instant.now()) : null, device.id(), actor.tenantId(), actor.userId());
        if (disabled) {
            jdbc.update("UPDATE auth_sessions SET revoked_at = CURRENT_TIMESTAMP WHERE device_id = ? AND revoked_at IS NULL",
                    device.id());
            jdbc.update("DELETE FROM realtime_connection_tickets WHERE tenant_id = ? AND user_id = ? AND device_id = ?",
                    actor.tenantId(), actor.userId(), device.id());
            eventPublisher.publishEvent(new UserAccessRevokedEvent(actor.tenantId(), actor.userId(), device.id()));
        }
        audit(actor.tenantId(), actor.userId(), actor.deviceId(), actor.sessionId(),
                disabled ? "DEVICE_DISABLED" : "DEVICE_RESTORED", "DEVICE", device.id().toString(), requestId);
    }

    @Transactional
    public ChallengeResult createDeviceChallenge(String tenantCode, String username, String password,
            DeviceDescriptor requestedDevice, String requestId) {
        UserCredentials user = requireActiveCredentials(tenantCode, username, password, requestId);
        DeviceDescriptor device = requestedDevice == null ? DeviceDescriptor.compatible() : requestedDevice.validated();
        UUID deviceId = pendingDevice(user.tenantId(), user.userId(), device);
        UUID challengeId = UUID.randomUUID();
        String code = String.format(java.util.Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        Instant expiresAt = Instant.now().plus(Duration.ofMinutes(10));
        jdbc.update("""
                INSERT INTO device_verification_challenges
                    (id, tenant_id, user_id, device_id, code_hash, expires_at, delivery_status)
                VALUES (?, ?, ?, ?, ?, ?, 'PENDING')
                """, challengeId, user.tenantId(), user.userId(), deviceId,
                TokenHasher.sha256(challengeId + ":" + code), Timestamp.from(expiresAt));
        DeviceChallengeDelivery.DeliveryResult delivery = challengeDelivery.deliver(user.tenantId(), user.userId(),
                challengeId, code);
        jdbc.update("UPDATE device_verification_challenges SET delivery_status = ? WHERE id = ?",
                delivery.delivered() ? "DELIVERED" : "FAILED", challengeId);
        audit(user.tenantId(), user.userId(), delivery.delivered() ? "DEVICE_CHALLENGE_DELIVERED" :
                "DEVICE_CHALLENGE_DELIVERY_FAILED", "DEVICE_CHALLENGE", challengeId.toString(), requestId);
        return new ChallengeResult(challengeId, expiresAt, delivery.delivered(), delivery.channelHint(),
                delivery.reviewCode());
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public LoginResult verifyDeviceChallenge(UUID challengeId, String code, String requestId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT c.tenant_id, c.user_id, c.device_id, c.code_hash, c.expires_at, c.failed_attempts,
                       c.max_attempts, c.used_at, c.delivery_status, u.display_name, u.role, u.status user_status,
                       t.status tenant_status, d.trust_status
                FROM device_verification_challenges c
                JOIN users u ON u.id = c.user_id AND u.tenant_id = c.tenant_id
                JOIN tenants t ON t.id = c.tenant_id
                JOIN account_devices d ON d.id = c.device_id AND d.tenant_id = c.tenant_id
                WHERE c.id = ? FOR UPDATE
                """, challengeId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "验证挑战不存在");
        }
        Map<String, Object> row = rows.getFirst();
        UUID tenantId = (UUID) row.get("tenant_id");
        UUID userId = (UUID) row.get("user_id");
        if (row.get("used_at") != null || !"DELIVERED".equals(row.get("delivery_status"))
                || ((Timestamp) row.get("expires_at")).toInstant().isBefore(Instant.now())
                || ((Number) row.get("failed_attempts")).intValue() >= ((Number) row.get("max_attempts")).intValue()
                || !"ACTIVE".equals(row.get("user_status")) || !"ACTIVE".equals(row.get("tenant_status"))
                || "DISABLED".equals(row.get("trust_status"))) {
            audit(tenantId, userId, "DEVICE_CHALLENGE_REJECTED", "DEVICE_CHALLENGE", challengeId.toString(), requestId);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "验证挑战不可用或已过期");
        }
        if (!MessageDigestSupport.constantTimeEquals((String) row.get("code_hash"),
                TokenHasher.sha256(challengeId + ":" + code))) {
            jdbc.update("UPDATE device_verification_challenges SET failed_attempts = failed_attempts + 1 WHERE id = ?",
                    challengeId);
            audit(tenantId, userId, "DEVICE_CHALLENGE_FAILED", "DEVICE_CHALLENGE", challengeId.toString(), requestId);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "验证码错误");
        }
        UUID deviceId = (UUID) row.get("device_id");
        jdbc.update("UPDATE device_verification_challenges SET used_at = CURRENT_TIMESTAMP WHERE id = ?", challengeId);
        jdbc.update("""
                UPDATE account_devices SET trust_status = 'TRUSTED', risk_status = 'NORMAL',
                    last_active_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id = ?
                """, deviceId);
        TokenPair tokens = issueTokens(tenantId, userId, deviceId);
        audit(tenantId, userId, deviceId, tokens.sessionId(), "DEVICE_CHALLENGE_VERIFIED", "DEVICE_CHALLENGE",
                challengeId.toString(), requestId);
        return new LoginResult(tenantId, userId, (String) row.get("display_name"), (String) row.get("role"), tokens);
    }

    @Override
    public PublicLoginPolicy loginPolicy(String tenantCode) {
        List<PublicLoginPolicy> rows = jdbc.query("""
                SELECT t.tenant_code, t.name, p.password_enabled, p.email_code_enabled, p.phone_code_enabled,
                       p.invitation_registration_enabled, p.open_registration_enabled
                FROM tenants t JOIN tenant_login_policies p ON p.tenant_id = t.id
                WHERE t.tenant_code = ? AND t.status = 'ACTIVE'
                """, (rs, row) -> new PublicLoginPolicy(rs.getString("tenant_code"), rs.getString("name"),
                        rs.getBoolean("password_enabled"), rs.getBoolean("email_code_enabled"),
                        rs.getBoolean("phone_code_enabled"), rs.getBoolean("invitation_registration_enabled"),
                        rs.getBoolean("open_registration_enabled")), tenantCode);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "企业不存在或不可用");
        return rows.getFirst();
    }

    @Override
    @Transactional
    public VerificationChallengeResult requestVerificationLogin(String tenantCode, String destination, String channel,
            String requestId) {
        String normalizedChannel = normalizeChannel(channel);
        String normalizedDestination = normalizeDestination(normalizedChannel, destination);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT t.id tenant_id, u.id user_id, u.status user_status, p.email_code_enabled,
                       p.phone_code_enabled
                FROM tenants t JOIN tenant_login_policies p ON p.tenant_id = t.id
                JOIN users u ON u.tenant_id = t.id
                WHERE t.tenant_code = ? AND t.status = 'ACTIVE'
                  AND ((? = 'EMAIL' AND lower(u.email) = lower(?)) OR (? = 'PHONE' AND u.phone = ?))
                """, tenantCode, normalizedChannel, normalizedDestination, normalizedChannel, normalizedDestination);
        if (rows.isEmpty() || !"ACTIVE".equals(rows.getFirst().get("user_status"))) {
            audit(null, null, "VERIFICATION_LOGIN_REQUEST_REJECTED", "USER", "hidden", requestId);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "企业或验证目标不正确");
        }
        Map<String, Object> row = rows.getFirst();
        boolean enabled = "EMAIL".equals(normalizedChannel) ? Boolean.TRUE.equals(row.get("email_code_enabled"))
                : Boolean.TRUE.equals(row.get("phone_code_enabled"));
        if (!enabled) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前企业未启用该验证码登录方式");
        UUID tenantId = (UUID) row.get("tenant_id");
        UUID userId = (UUID) row.get("user_id");
        UUID challengeId = UUID.randomUUID();
        String code = verificationCode();
        Instant expiresAt = Instant.now().plus(Duration.ofMinutes(10));
        String hint = mask(normalizedChannel, normalizedDestination);
        jdbc.update("""
                INSERT INTO identity_verification_challenges
                    (id, tenant_id, user_id, purpose, channel, destination_hash, destination_hint, code_hash,
                     expires_at, delivery_status)
                VALUES (?, ?, ?, 'LOGIN', ?, ?, ?, ?, ?, 'PENDING')
                """, challengeId, tenantId, userId, normalizedChannel, TokenHasher.sha256(normalizedDestination), hint,
                TokenHasher.sha256(challengeId + ":" + code), Timestamp.from(expiresAt));
        VerificationCodeDelivery.DeliveryResult delivery = verificationDelivery.deliver(tenantId, userId, challengeId,
                normalizedChannel, normalizedDestination, code);
        jdbc.update("UPDATE identity_verification_challenges SET delivery_status = ? WHERE id = ?",
                delivery.delivered() ? "DELIVERED" : "FAILED", challengeId);
        audit(tenantId, userId, delivery.delivered() ? "VERIFICATION_LOGIN_DELIVERED" :
                "VERIFICATION_LOGIN_DELIVERY_FAILED", "IDENTITY_CHALLENGE", challengeId.toString(), requestId);
        return new VerificationChallengeResult(challengeId, expiresAt, delivery.delivered(), normalizedChannel,
                delivery.channelHint(), delivery.reviewCode());
    }

    @Override
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public LoginResult verifyVerificationLogin(UUID challengeId, String code, DeviceDescriptor requestedDevice,
            String requestId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT c.tenant_id, c.user_id, c.code_hash, c.expires_at, c.failed_attempts, c.max_attempts,
                       c.used_at, c.delivery_status, u.display_name, u.role, u.status user_status, t.status tenant_status
                FROM identity_verification_challenges c
                JOIN users u ON u.id = c.user_id AND u.tenant_id = c.tenant_id
                JOIN tenants t ON t.id = c.tenant_id
                WHERE c.id = ? AND c.purpose = 'LOGIN' FOR UPDATE
                """, challengeId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "验证挑战不存在");
        Map<String, Object> row = rows.getFirst();
        UUID tenantId = (UUID) row.get("tenant_id");
        UUID userId = (UUID) row.get("user_id");
        if (row.get("used_at") != null || !"DELIVERED".equals(row.get("delivery_status"))
                || ((Timestamp) row.get("expires_at")).toInstant().isBefore(Instant.now())
                || ((Number) row.get("failed_attempts")).intValue() >= ((Number) row.get("max_attempts")).intValue()
                || !"ACTIVE".equals(row.get("user_status")) || !"ACTIVE".equals(row.get("tenant_status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "验证挑战不可用或已过期");
        }
        if (!MessageDigestSupport.constantTimeEquals((String) row.get("code_hash"),
                TokenHasher.sha256(challengeId + ":" + code))) {
            jdbc.update("UPDATE identity_verification_challenges SET failed_attempts = failed_attempts + 1 WHERE id = ?",
                    challengeId);
            audit(tenantId, userId, "VERIFICATION_LOGIN_FAILED", "IDENTITY_CHALLENGE", challengeId.toString(), requestId);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "验证码错误");
        }
        DeviceDescriptor device = requestedDevice == null ? DeviceDescriptor.compatible() : requestedDevice.validated();
        UUID deviceId = resolveLoginDevice(tenantId, userId, device, requestId);
        jdbc.update("UPDATE identity_verification_challenges SET used_at = CURRENT_TIMESTAMP WHERE id = ?", challengeId);
        TokenPair tokens = issueTokens(tenantId, userId, deviceId);
        audit(tenantId, userId, deviceId, tokens.sessionId(), "VERIFICATION_LOGIN_SUCCEEDED", "USER",
                userId.toString(), requestId);
        return new LoginResult(tenantId, userId, (String) row.get("display_name"), (String) row.get("role"), tokens);
    }

    @Override
    public LoginPolicy loginPolicy(AuthPrincipal actor) {
        requireTenantAdmin(actor);
        return policy(actor.tenantId());
    }

    @Override
    @Transactional
    public LoginPolicy updateLoginPolicy(AuthPrincipal actor, boolean passwordEnabled, boolean emailCodeEnabled,
            boolean phoneCodeEnabled, boolean invitationRegistrationEnabled, boolean openRegistrationEnabled,
            String requestId) {
        requireTenantAdmin(actor);
        if (!passwordEnabled && !emailCodeEnabled && !phoneCodeEnabled) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "至少保留一种登录方式");
        }
        jdbc.update("""
                UPDATE tenant_login_policies SET password_enabled = ?, email_code_enabled = ?,
                    phone_code_enabled = ?, invitation_registration_enabled = ?, open_registration_enabled = ?,
                    updated_by = ?, updated_at = CURRENT_TIMESTAMP WHERE tenant_id = ?
                """, passwordEnabled, emailCodeEnabled, phoneCodeEnabled, invitationRegistrationEnabled,
                openRegistrationEnabled, actor.userId(), actor.tenantId());
        audit(actor, "LOGIN_POLICY_UPDATED", "TENANT_LOGIN_POLICY", actor.tenantId().toString(), requestId);
        return policy(actor.tenantId());
    }

    @Override
    @Transactional
    public InvitationResult createInvitation(AuthPrincipal actor, String username, String displayName, String email,
            String phone, int expiresInHours, int maxUses, String requestId) {
        requireTenantAdmin(actor);
        LoginPolicy policy = policy(actor.tenantId());
        if (!policy.invitationRegistrationEnabled()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "企业已关闭邀请注册");
        }
        int hours = Math.max(1, Math.min(expiresInHours, 24 * 30));
        int uses = Math.max(1, Math.min(maxUses, 1000));
        String token = randomToken();
        UUID id = UUID.randomUUID();
        Instant expiresAt = Instant.now().plus(Duration.ofHours(hours));
        jdbc.update("""
                INSERT INTO invitations
                    (id, tenant_id, username, display_name, email, phone, invite_token_hash, expires_at,
                     max_uses, used_count, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?)
                """, id, actor.tenantId(), blankToNull(username), blankToNull(displayName), blankToNull(email),
                blankToNull(phone), TokenHasher.sha256(token), Timestamp.from(expiresAt), uses, actor.userId());
        audit(actor, "INVITATION_CREATED", "INVITATION", id.toString(), requestId);
        return invitation(actor.tenantId(), id, token);
    }

    @Override
    public List<InvitationResult> invitations(AuthPrincipal actor) {
        requireTenantAdmin(actor);
        return jdbc.query(invitationSelect() + " WHERE i.tenant_id = ? ORDER BY i.created_at DESC, i.id",
                invitationMapper(null), actor.tenantId());
    }

    @Override
    @Transactional
    public void revokeInvitation(AuthPrincipal actor, UUID invitationId, String confirmation, String requestId) {
        requireTenantAdmin(actor);
        if (!"REVOKE_INVITATION".equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "确认词必须为 REVOKE_INVITATION");
        }
        if (jdbc.update("UPDATE invitations SET revoked_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP " +
                "WHERE id = ? AND tenant_id = ? AND revoked_at IS NULL", invitationId, actor.tenantId()) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "邀请不存在或已撤销");
        }
        audit(actor, "INVITATION_REVOKED", "INVITATION", invitationId.toString(), requestId);
    }

    @Override
    public InvitationRegistrationResult inspectInvitation(String token) {
        InvitationRow invitation = validInvitation(token, false);
        return invitation.registration();
    }

    @Override
    @Transactional
    public LoginResult acceptInvitation(String token, String username, String displayName, String password, String email,
            String phone, DeviceDescriptor requestedDevice, String requestId) {
        InvitationRow invitation = validInvitation(token, true);
        String finalUsername = firstNonBlank(username, invitation.username());
        String finalDisplayName = firstNonBlank(displayName, invitation.displayName());
        String finalEmail = firstNonBlank(email, invitation.email());
        String finalPhone = firstNonBlank(phone, invitation.phone());
        if (finalUsername == null || finalUsername.length() > 120 || finalDisplayName == null
                || finalDisplayName.length() > 120 || password == null || password.length() < 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "账号、姓名或密码不符合要求");
        }
        UUID userId = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO users (id, tenant_id, username, display_name, password_hash, status, role, email, phone)
                    VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'MEMBER', ?, ?)
                    """, userId, invitation.tenantId(), finalUsername.trim(), finalDisplayName.trim(),
                    passwordEncoder.encode(password), blankToNull(finalEmail), blankToNull(finalPhone));
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "账号、邮箱或手机号已被使用");
        }
        jdbc.update("""
                UPDATE invitations SET used_count = used_count + 1,
                    accepted_at = COALESCE(accepted_at, CURRENT_TIMESTAMP), updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND tenant_id = ?
                """, invitation.id(), invitation.tenantId());
        DeviceDescriptor device = requestedDevice == null ? DeviceDescriptor.compatible() : requestedDevice.validated();
        UUID deviceId = resolveLoginDevice(invitation.tenantId(), userId, device, requestId);
        TokenPair tokens = issueTokens(invitation.tenantId(), userId, deviceId);
        audit(invitation.tenantId(), userId, deviceId, tokens.sessionId(), "INVITATION_ACCEPTED", "INVITATION",
                invitation.id().toString(), requestId);
        return new LoginResult(invitation.tenantId(), userId, finalDisplayName.trim(), "MEMBER", tokens);
    }

    private TokenPair issueTokens(UUID tenantId, UUID userId, UUID deviceId) {
        String access = randomToken();
        String refresh = randomToken();
        Instant now = Instant.now();
        jdbc.queryForObject("SELECT id FROM account_devices WHERE id = ? AND tenant_id = ? AND user_id = ? FOR UPDATE",
                UUID.class, deviceId, tenantId, userId);
        List<UUID> replacedSessions = jdbc.query("""
                SELECT id FROM auth_sessions WHERE tenant_id = ? AND user_id = ? AND device_id = ?
                    AND revoked_at IS NULL FOR UPDATE
                """, (rs, row) -> rs.getObject("id", UUID.class), tenantId, userId, deviceId);
        if (!replacedSessions.isEmpty()) {
            jdbc.update("UPDATE auth_sessions SET revoked_at = CURRENT_TIMESTAMP WHERE tenant_id = ? AND user_id = ? "
                    + "AND device_id = ? AND revoked_at IS NULL", tenantId, userId, deviceId);
            jdbc.update("DELETE FROM realtime_connection_tickets WHERE tenant_id = ? AND user_id = ? AND device_id = ?",
                    tenantId, userId, deviceId);
            replacedSessions.forEach(sessionId -> eventPublisher.publishEvent(
                    new UserAccessRevokedEvent(tenantId, userId, deviceId, sessionId)));
        }
        UUID sessionId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO auth_sessions (id, tenant_id, user_id, device_id, access_token_hash, refresh_token_hash,
                                           access_expires_at, refresh_expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, sessionId, tenantId, userId, deviceId, TokenHasher.sha256(access), TokenHasher.sha256(refresh),
                Timestamp.from(now.plus(ACCESS_LIFETIME)), Timestamp.from(now.plus(REFRESH_LIFETIME)));
        return new TokenPair(access, refresh, now.plus(ACCESS_LIFETIME), now.plus(REFRESH_LIFETIME), sessionId);
    }

    private LoginPolicy policy(UUID tenantId) {
        return jdbc.queryForObject("""
                SELECT password_enabled, email_code_enabled, phone_code_enabled, invitation_registration_enabled,
                       open_registration_enabled, updated_at
                FROM tenant_login_policies WHERE tenant_id = ?
                """, (rs, row) -> new LoginPolicy(rs.getBoolean("password_enabled"),
                        rs.getBoolean("email_code_enabled"), rs.getBoolean("phone_code_enabled"),
                        rs.getBoolean("invitation_registration_enabled"), rs.getBoolean("open_registration_enabled"),
                        rs.getTimestamp("updated_at").toInstant()), tenantId);
    }

    private String invitationSelect() {
        return """
                SELECT i.id, i.username, i.display_name, i.email, i.phone, i.max_uses, i.used_count,
                       i.expires_at, i.revoked_at, i.created_at
                FROM invitations i
                """;
    }

    private org.springframework.jdbc.core.RowMapper<InvitationResult> invitationMapper(String token) {
        return (rs, row) -> new InvitationResult(rs.getObject("id", UUID.class), token, rs.getString("username"),
                rs.getString("display_name"), rs.getString("email"), rs.getString("phone"), rs.getInt("max_uses"),
                rs.getInt("used_count"), rs.getTimestamp("expires_at").toInstant(),
                rs.getTimestamp("revoked_at") == null ? null : rs.getTimestamp("revoked_at").toInstant(),
                rs.getTimestamp("created_at").toInstant());
    }

    private InvitationResult invitation(UUID tenantId, UUID invitationId, String token) {
        List<InvitationResult> rows = jdbc.query(invitationSelect() + " WHERE i.tenant_id = ? AND i.id = ?",
                invitationMapper(token), tenantId, invitationId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "邀请不存在");
        return rows.getFirst();
    }

    private InvitationRow validInvitation(String token, boolean lock) {
        if (token == null || token.isBlank()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "邀请不存在");
        List<InvitationRow> rows = jdbc.query("""
                SELECT i.id, i.tenant_id, t.tenant_code, t.name tenant_name, i.username, i.display_name,
                       i.email, i.phone, i.max_uses, i.used_count, i.expires_at, i.revoked_at,
                       p.invitation_registration_enabled
                FROM invitations i JOIN tenants t ON t.id = i.tenant_id
                JOIN tenant_login_policies p ON p.tenant_id = i.tenant_id
                WHERE i.invite_token_hash = ?
                """ + (lock ? " FOR UPDATE" : ""), (rs, row) -> new InvitationRow(rs.getObject("id", UUID.class),
                        rs.getObject("tenant_id", UUID.class), rs.getString("tenant_code"), rs.getString("tenant_name"),
                        rs.getString("username"), rs.getString("display_name"), rs.getString("email"),
                        rs.getString("phone"), rs.getInt("max_uses"), rs.getInt("used_count"),
                        rs.getTimestamp("expires_at").toInstant(), rs.getTimestamp("revoked_at") == null ? null :
                        rs.getTimestamp("revoked_at").toInstant(), rs.getBoolean("invitation_registration_enabled")),
                TokenHasher.sha256(token.trim()));
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "邀请不存在");
        InvitationRow row = rows.getFirst();
        if (!row.registrationEnabled() || row.revokedAt() != null || row.expiresAt().isBefore(Instant.now())
                || row.usedCount() >= row.maxUses()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "邀请已失效、已撤销或已用完");
        }
        return row;
    }

    private String normalizeChannel(String channel) {
        String value = channel == null ? "" : channel.trim().toUpperCase(java.util.Locale.ROOT);
        if (!List.of("EMAIL", "PHONE").contains(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "验证码渠道必须为 EMAIL 或 PHONE");
        }
        return value;
    }

    private String normalizeDestination(String channel, String destination) {
        String value = destination == null ? "" : destination.trim();
        if ("EMAIL".equals(channel)) value = value.toLowerCase(java.util.Locale.ROOT);
        if ("EMAIL".equals(channel) && !value.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "邮箱格式不正确");
        }
        if ("PHONE".equals(channel) && !value.matches("^\\+?[0-9]{6,20}$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "手机号格式不正确");
        }
        return value;
    }

    private String verificationCode() {
        return String.format(java.util.Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
    }

    private String mask(String channel, String destination) {
        if ("EMAIL".equals(channel)) {
            int at = destination.indexOf('@');
            return destination.substring(0, 1) + "***" + destination.substring(at);
        }
        return "***" + destination.substring(Math.max(0, destination.length() - 4));
    }

    private String blankToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private String firstNonBlank(String primary, String fallback) {
        String result = blankToNull(primary);
        return result == null ? blankToNull(fallback) : result;
    }

    private String randomToken() {
        byte[] bytes = new byte[48];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private UUID resolveLoginDevice(UUID tenantId, UUID userId, DeviceDescriptor device, String requestId) {
        String identifierHash = TokenHasher.sha256(device.identifier());
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, trust_status FROM account_devices
                WHERE tenant_id = ? AND user_id = ? AND device_identifier_hash = ?
                """, tenantId, userId, identifierHash);
        if (!rows.isEmpty()) {
            Map<String, Object> existing = rows.getFirst();
            if ("DISABLED".equals(existing.get("trust_status"))) {
                audit(tenantId, userId, "DEVICE_LOGIN_BLOCKED", "DEVICE", existing.get("id").toString(), requestId);
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "该设备已被禁用");
            }
            if (!"TRUSTED".equals(existing.get("trust_status"))) {
                audit(tenantId, userId, "DEVICE_VERIFICATION_REQUIRED", "DEVICE", existing.get("id").toString(), requestId);
                throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED, "新设备需要完成验证");
            }
            UUID id = (UUID) existing.get("id");
            jdbc.update("""
                    UPDATE account_devices SET display_name = ?, platform = ?, last_active_at = CURRENT_TIMESTAMP,
                        updated_at = CURRENT_TIMESTAMP WHERE id = ?
                    """, device.name(), device.platform(), id);
            return id;
        }
        Integer modernDevices = jdbc.queryForObject("""
                SELECT COUNT(*) FROM account_devices
                WHERE tenant_id = ? AND user_id = ? AND platform <> 'COMPATIBLE'
                """, Integer.class, tenantId, userId);
        UUID id = UUID.randomUUID();
        boolean firstModernDevice = modernDevices == null || modernDevices == 0;
        jdbc.update("""
                INSERT INTO account_devices
                    (id, tenant_id, user_id, device_identifier_hash, display_name, platform, trust_status, risk_status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, tenantId, userId, identifierHash, device.name(), device.platform(),
                firstModernDevice ? "TRUSTED" : "PENDING", firstModernDevice ? "NORMAL" : "NEW_DEVICE");
        audit(tenantId, userId, "DEVICE_REGISTERED", "DEVICE", id.toString(), requestId);
        if (!firstModernDevice) {
            audit(tenantId, userId, "DEVICE_VERIFICATION_REQUIRED", "DEVICE", id.toString(), requestId);
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED, "新设备需要完成验证");
        }
        return id;
    }

    private UserCredentials requireActiveCredentials(String tenantCode, String username, String password,
            String requestId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT t.id tenant_id, t.status tenant_status, u.id user_id, u.password_hash, u.status user_status
                FROM tenants t JOIN users u ON u.tenant_id = t.id
                WHERE t.tenant_code = ? AND u.username = ?
                """, tenantCode, username);
        if (rows.isEmpty() || !"ACTIVE".equals(rows.getFirst().get("tenant_status"))
                || !"ACTIVE".equals(rows.getFirst().get("user_status"))
                || !passwordEncoder.matches(password, (String) rows.getFirst().get("password_hash"))) {
            audit(rows.isEmpty() ? null : (UUID) rows.getFirst().get("tenant_id"),
                    rows.isEmpty() ? null : (UUID) rows.getFirst().get("user_id"),
                    "DEVICE_CHALLENGE_AUTH_FAILED", "USER", username, requestId);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号或密码错误");
        }
        return new UserCredentials((UUID) rows.getFirst().get("tenant_id"),
                (UUID) rows.getFirst().get("user_id"));
    }

    private UUID pendingDevice(UUID tenantId, UUID userId, DeviceDescriptor device) {
        String identifierHash = TokenHasher.sha256(device.identifier());
        List<UUID> ids = jdbc.query("""
                SELECT id FROM account_devices
                WHERE tenant_id = ? AND user_id = ? AND device_identifier_hash = ? AND trust_status = 'PENDING'
                """, (rs, row) -> rs.getObject("id", UUID.class), tenantId, userId, identifierHash);
        if (!ids.isEmpty()) {
            return ids.getFirst();
        }
        List<String> statuses = jdbc.query("""
                SELECT trust_status FROM account_devices
                WHERE tenant_id = ? AND user_id = ? AND device_identifier_hash = ?
                """, (rs, row) -> rs.getString(1), tenantId, userId, identifierHash);
        if (!statuses.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "TRUSTED".equals(statuses.getFirst()) ? "该设备已经验证" : "该设备已被禁用");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO account_devices
                    (id, tenant_id, user_id, device_identifier_hash, display_name, platform, trust_status, risk_status)
                VALUES (?, ?, ?, ?, ?, ?, 'PENDING', 'NEW_DEVICE')
                """, id, tenantId, userId, identifierHash, device.name(), device.platform());
        return id;
    }

    private DeviceOwner requireOwnDevice(AuthPrincipal actor, UUID deviceId) {
        List<DeviceOwner> devices = jdbc.query("""
                SELECT id FROM account_devices WHERE id = ? AND tenant_id = ? AND user_id = ?
                """, (rs, row) -> new DeviceOwner(rs.getObject("id", UUID.class)), deviceId, actor.tenantId(),
                actor.userId());
        if (devices.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "设备不存在");
        }
        return devices.getFirst();
    }

    private void requireTenantAdmin(AuthPrincipal actor) {
        if (!actor.isTenantAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "需要企业管理员权限");
        }
    }

    private String validatedReason(String reason) {
        String value = reason == null ? "" : reason.trim();
        if (value.length() < 2 || value.length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "原因长度必须为 2 至 500 个字符");
        }
        return value;
    }

    private void revokeUserAccess(UUID tenantId, UUID userId) {
        jdbc.update("UPDATE auth_sessions SET revoked_at = CURRENT_TIMESTAMP WHERE tenant_id = ? AND user_id = ? "
                + "AND revoked_at IS NULL", tenantId, userId);
        jdbc.update("DELETE FROM realtime_connection_tickets WHERE tenant_id = ? AND user_id = ?", tenantId, userId);
        eventPublisher.publishEvent(new UserAccessRevokedEvent(tenantId, userId));
    }

    private LifecycleUser lifecycleUser(UUID tenantId, UUID userId) {
        return jdbc.query("""
                SELECT id, username, display_name, status, role, updated_at
                FROM users WHERE tenant_id = ? AND id = ?
                """, rs -> {
                    if (!rs.next()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "租户内用户不存在");
                    return new LifecycleUser(rs.getObject("id", UUID.class), rs.getString("username"),
                            rs.getString("display_name"), rs.getString("status"), rs.getString("role"),
                            rs.getTimestamp("updated_at").toInstant());
                }, tenantId, userId);
    }

    private void auditWithReason(AuthPrincipal actor, String eventType, String targetType, String targetId,
            String requestId, String reason) {
        auditLog.append(actor, eventType, targetType, targetId, requestId, Map.of("reason", reason));
    }

    private String handoffSelect() {
        return """
                SELECT h.id, h.departing_user_id, departing.display_name departing_name,
                       h.recipient_user_id, recipient.display_name recipient_name, h.requested_by,
                       requester.display_name requester_name, h.approved_by, approver.display_name approver_name,
                       h.reason, h.status, h.requested_at, h.approved_at
                FROM account_handoffs h
                JOIN users departing ON departing.id = h.departing_user_id AND departing.tenant_id = h.tenant_id
                JOIN users recipient ON recipient.id = h.recipient_user_id AND recipient.tenant_id = h.tenant_id
                JOIN users requester ON requester.id = h.requested_by AND requester.tenant_id = h.tenant_id
                LEFT JOIN users approver ON approver.id = h.approved_by AND approver.tenant_id = h.tenant_id
                """;
    }

    private org.springframework.jdbc.core.RowMapper<HandoffResult> handoffMapper() {
        return (rs, row) -> new HandoffResult(rs.getObject("id", UUID.class),
                rs.getObject("departing_user_id", UUID.class), rs.getString("departing_name"),
                rs.getObject("recipient_user_id", UUID.class), rs.getString("recipient_name"),
                rs.getObject("requested_by", UUID.class), rs.getString("requester_name"),
                rs.getObject("approved_by", UUID.class), rs.getString("approver_name"), rs.getString("reason"),
                rs.getString("status"), rs.getTimestamp("requested_at").toInstant(),
                rs.getTimestamp("approved_at") == null ? null : rs.getTimestamp("approved_at").toInstant());
    }

    private HandoffResult handoff(UUID tenantId, UUID handoffId) {
        List<HandoffResult> rows = jdbc.query(handoffSelect() + " WHERE h.tenant_id = ? AND h.id = ?",
                handoffMapper(), tenantId, handoffId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "离职交接不存在");
        return rows.getFirst();
    }

    private boolean isLocked(String tenantCode, String username) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM login_attempts
                WHERE tenant_code = ? AND username = ? AND locked_until > CURRENT_TIMESTAMP
                """, Integer.class, tenantCode, username);
        return count != null && count > 0;
    }

    private void registerFailure(String tenantCode, String username) {
        jdbc.update("""
                INSERT INTO login_attempts (tenant_code, username, failed_count, first_failed_at, locked_until)
                VALUES (?, ?, 1, CURRENT_TIMESTAMP, NULL)
                ON CONFLICT (tenant_code, username) DO UPDATE SET
                    failed_count = CASE
                        WHEN login_attempts.first_failed_at < CURRENT_TIMESTAMP - INTERVAL '15 minutes' THEN 1
                        ELSE login_attempts.failed_count + 1
                    END,
                    first_failed_at = CASE
                        WHEN login_attempts.first_failed_at < CURRENT_TIMESTAMP - INTERVAL '15 minutes'
                        THEN CURRENT_TIMESTAMP ELSE login_attempts.first_failed_at END,
                    locked_until = CASE
                        WHEN login_attempts.failed_count + 1 >= 5 THEN CURRENT_TIMESTAMP + INTERVAL '15 minutes'
                        ELSE login_attempts.locked_until END,
                    updated_at = CURRENT_TIMESTAMP
                """, tenantCode, username);
    }

    private void audit(UUID tenantId, UUID actorUserId, String eventType, String targetType, String targetId,
            String requestId) {
        audit(tenantId, actorUserId, null, null, eventType, targetType, targetId, requestId);
    }

    private void audit(AuthPrincipal actor, String eventType, String targetType, String targetId, String requestId) {
        audit(actor.tenantId(), actor.userId(), actor.deviceId(), actor.sessionId(), eventType, targetType, targetId,
                requestId);
    }

    private void audit(UUID tenantId, UUID actorUserId, UUID deviceId, UUID sessionId, String eventType,
            String targetType, String targetId, String requestId) {
        auditLog.append(new AuditEntry(tenantId, actorUserId, deviceId, sessionId, eventType, targetType, targetId,
                requestId));
    }

    

    

    

    

    

    

    private record UserCredentials(UUID tenantId, UUID userId) { }

    private record DeviceOwner(UUID id) { }

    private record InvitationRow(UUID id, UUID tenantId, String tenantCode, String tenantName, String username,
            String displayName, String email, String phone, int maxUses, int usedCount, Instant expiresAt,
            Instant revokedAt, boolean registrationEnabled) {
        InvitationRegistrationResult registration() {
            return new InvitationRegistrationResult(id, tenantCode, tenantName, username, displayName, email, phone,
                    maxUses - usedCount, expiresAt);
        }
    }

    

    

    private enum LifecycleAction {
        FREEZE("FROZEN", "FREEZE_ACCOUNT", "USER_FROZEN"),
        DEACTIVATE("DEACTIVATED", "DEACTIVATE_ACCOUNT", "USER_DEACTIVATED"),
        RESTORE("ACTIVE", "RESTORE_ACCOUNT", "USER_RESTORED"),
        TERMINATE("TERMINATED", "TERMINATE_ACCOUNT", "USER_TERMINATED");

        private final String status;
        private final String confirmation;
        private final String eventType;

        LifecycleAction(String status, String confirmation, String eventType) {
            this.status = status;
            this.confirmation = confirmation;
            this.eventType = eventType;
        }

        String status() { return status; }
        String confirmation() { return confirmation; }
        String eventType() { return eventType; }

        static LifecycleAction from(String value) {
            try {
                return valueOf(value == null ? "" : value.toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不支持的账号生命周期动作");
            }
        }
    }

    
}
