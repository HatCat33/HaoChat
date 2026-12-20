package com.haochat.identity;

import com.haochat.identity.api.DeviceChallengeDelivery;
import com.haochat.shared.audit.AuditLogPort.AuditEntry;
import com.haochat.shared.audit.AuditLogPort;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Stable application port; database implementation lives in the module infrastructure package. */
public abstract class IdentityService {
    public abstract BootstrapResult bootstrap(String tenantCode, String tenantName, String username, String displayName,
                String password, String requestId);

    public abstract LoginResult login(String tenantCode, String username, String password, String requestId);

    public abstract LoginResult login(String tenantCode, String username, String password, DeviceDescriptor requestedDevice,
                String requestId);

    public abstract LoginResult refresh(String refreshToken, String requestId);

    public abstract void logout(AuthPrincipal principal, String accessToken, String requestId);

    public abstract UserResult createUser(AuthPrincipal actor, String username, String displayName, String password,
                String requestId);

    public abstract UserResult me(AuthPrincipal principal);

    public abstract List<LifecycleUser> lifecycleUsers(AuthPrincipal actor);

    public abstract LifecycleUser changeTenantRole(AuthPrincipal actor, UUID userId, String role, String confirmation,
                String requestId);

    public abstract LifecycleUser changeLifecycle(AuthPrincipal actor, UUID userId, String action, String reason,
                String confirmation, String requestId);

    public LifecycleUser changeLifecycle(AuthPrincipal actor, UUID userId, String action, String reason,
                String confirmation, String idempotencyKey, String requestId) {
        return changeLifecycle(actor, userId, action, reason, confirmation, requestId);
    }

    public abstract HandoffResult requestHandoff(AuthPrincipal actor, UUID departingUserId, UUID recipientUserId,
                String reason, String confirmation, String requestId);

    public abstract List<HandoffResult> handoffs(AuthPrincipal actor);

    public abstract HandoffResult approveHandoff(AuthPrincipal actor, UUID handoffId, String confirmation, String requestId);

    public abstract List<DeviceResult> devices(AuthPrincipal actor, String accessToken);

    public abstract void revokeDeviceSessions(AuthPrincipal actor, UUID deviceId, String confirmation, String requestId);

    public abstract void changeDeviceStatus(AuthPrincipal actor, UUID deviceId, boolean disabled, String confirmation,
                String requestId);

    public abstract ChallengeResult createDeviceChallenge(String tenantCode, String username, String password,
                DeviceDescriptor requestedDevice, String requestId);

    public abstract LoginResult verifyDeviceChallenge(UUID challengeId, String code, String requestId);

    public abstract PublicLoginPolicy loginPolicy(String tenantCode);

    public abstract VerificationChallengeResult requestVerificationLogin(String tenantCode, String destination,
                String channel, String requestId);

    public abstract LoginResult verifyVerificationLogin(UUID challengeId, String code,
                DeviceDescriptor requestedDevice, String requestId);

    public abstract LoginPolicy loginPolicy(AuthPrincipal actor);

    public abstract LoginPolicy updateLoginPolicy(AuthPrincipal actor, boolean passwordEnabled,
                boolean emailCodeEnabled, boolean phoneCodeEnabled, boolean invitationRegistrationEnabled,
                boolean openRegistrationEnabled, String requestId);

    public abstract InvitationResult createInvitation(AuthPrincipal actor, String username, String displayName,
                String email, String phone, int expiresInHours, int maxUses, String requestId);

    public abstract List<InvitationResult> invitations(AuthPrincipal actor);

    public abstract void revokeInvitation(AuthPrincipal actor, UUID invitationId, String confirmation,
                String requestId);

    public abstract InvitationRegistrationResult inspectInvitation(String token);

    public abstract LoginResult acceptInvitation(String token, String username, String displayName, String password,
                String email, String phone, DeviceDescriptor requestedDevice, String requestId);

    public record BootstrapResult(UUID tenantId, UUID userId) {
        }

    public record TokenPair(String accessToken, String refreshToken, Instant accessExpiresAt, Instant refreshExpiresAt,
                UUID sessionId) {
        }

    public record LoginResult(UUID tenantId, UUID userId, String displayName, String role, TokenPair tokens) {
        }

    public record DeviceDescriptor(String identifier, String name, String platform) {
        public static DeviceDescriptor compatible() {
                return new DeviceDescriptor("haochat-compatible-device", "兼容客户端", "COMPATIBLE");
            }
    
        public DeviceDescriptor validated() {
                if (identifier == null || !identifier.matches("[A-Za-z0-9_-]{16,128}")) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "设备标识格式不正确");
                }
                String cleanName = name == null ? "" : name.trim();
                if (cleanName.isEmpty() || cleanName.length() > 120) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "设备名称长度不正确");
                }
                String cleanPlatform = platform == null ? "" : platform.toUpperCase(java.util.Locale.ROOT);
                if (!List.of("WEB", "WINDOWS", "ANDROID", "IOS", "COMPATIBLE").contains(cleanPlatform)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "设备平台不受支持");
                }
                return new DeviceDescriptor(identifier, cleanName, cleanPlatform);
            }
        }

    public record DeviceResult(UUID id, String name, String platform, String trustStatus, String riskStatus,
                Instant firstSeenAt, Instant lastActiveAt, boolean current, int activeSessionCount) { }

    public record ChallengeResult(UUID challengeId, Instant expiresAt, boolean delivered, String channelHint,
                String reviewCode) { }

    public record VerificationChallengeResult(UUID challengeId, Instant expiresAt, boolean delivered,
                String channel, String channelHint, String reviewCode) { }

    public record PublicLoginPolicy(String tenantCode, String tenantName, boolean passwordEnabled,
                boolean emailCodeEnabled, boolean phoneCodeEnabled, boolean invitationRegistrationEnabled,
                boolean openRegistrationEnabled) { }

    public record LoginPolicy(boolean passwordEnabled, boolean emailCodeEnabled, boolean phoneCodeEnabled,
                boolean invitationRegistrationEnabled, boolean openRegistrationEnabled, Instant updatedAt) { }

    public record InvitationResult(UUID id, String token, String username, String displayName, String email,
                String phone, int maxUses, int usedCount, Instant expiresAt, Instant revokedAt, Instant createdAt) { }

    public record InvitationRegistrationResult(UUID invitationId, String tenantCode, String tenantName,
                String username, String displayName, String email, String phone, int remainingUses,
                Instant expiresAt) { }

    public record LifecycleUser(UUID id, String username, String displayName, String status, String role,
                Instant updatedAt) { }

    public record HandoffResult(UUID id, UUID departingUserId, String departingName, UUID recipientUserId,
                String recipientName, UUID requestedBy, String requesterName, UUID approvedBy, String approverName,
                String reason, String status, Instant requestedAt, Instant approvedAt) { }

    public record UserResult(UUID id, UUID tenantId, String username, String displayName, String status, String role,
                String tenantCode, String tenantName, UUID deviceId, String deviceName, String devicePlatform) {
            public UserResult(UUID id, UUID tenantId, String username, String displayName, String status, String role) {
                this(id, tenantId, username, displayName, status, role, null, null, null, null, null);
            }
        }
}
