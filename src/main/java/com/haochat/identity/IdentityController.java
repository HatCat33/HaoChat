package com.haochat.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/identity")
public class IdentityController {

    private final IdentityService identityService;
    private final boolean bootstrapEnabled;
    private final String bootstrapToken;

    public IdentityController(IdentityService identityService,
            @Value("${haochat.identity.bootstrap-enabled:true}") boolean bootstrapEnabled,
            @Value("${haochat.identity.bootstrap-token:}") String bootstrapToken) {
        this.identityService = identityService;
        this.bootstrapEnabled = bootstrapEnabled;
        this.bootstrapToken = bootstrapToken;
    }

    @PostMapping("/bootstrap")
    @ResponseStatus(HttpStatus.CREATED)
    BootstrapResponse bootstrap(@Valid @RequestBody BootstrapRequest request,
            @RequestHeader(name = "X-HaoChat-Bootstrap-Token", required = false) String suppliedBootstrapToken,
            HttpServletRequest httpRequest) {
        if (!bootstrapEnabled || (!bootstrapToken.isBlank() && !MessageDigest.isEqual(
                bootstrapToken.getBytes(StandardCharsets.UTF_8),
                (suppliedBootstrapToken == null ? "" : suppliedBootstrapToken).getBytes(StandardCharsets.UTF_8)))) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND, "请求的资源不存在");
        }
        IdentityService.BootstrapResult result = identityService.bootstrap(request.tenantCode(), request.tenantName(),
                request.username(), request.displayName(), request.password(), requestId(httpRequest));
        return new BootstrapResponse(result.tenantId(), result.userId());
    }

    @PostMapping("/login")
    LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return LoginResponse.from(identityService.login(request.tenantCode(), request.username(), request.password(),
                device(httpRequest), requestId(httpRequest)));
    }

    @PostMapping("/refresh")
    LoginResponse refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest httpRequest) {
        return LoginResponse.from(identityService.refresh(request.refreshToken(), requestId(httpRequest)));
    }

    @GetMapping("/login-policy/{tenantCode}")
    IdentityService.PublicLoginPolicy publicLoginPolicy(@PathVariable String tenantCode) {
        return identityService.loginPolicy(tenantCode);
    }

    @PostMapping("/verification-logins")
    @ResponseStatus(HttpStatus.CREATED)
    IdentityService.VerificationChallengeResult requestVerificationLogin(
            @Valid @RequestBody VerificationLoginRequest body, HttpServletRequest request) {
        return identityService.requestVerificationLogin(body.tenantCode(), body.destination(), body.channel(),
                requestId(request));
    }

    @PostMapping("/verification-logins/{challengeId}/verify")
    LoginResponse verifyVerificationLogin(@PathVariable UUID challengeId,
            @Valid @RequestBody VerifyChallengeRequest body, HttpServletRequest request) {
        return LoginResponse.from(identityService.verifyVerificationLogin(challengeId, body.code(),
                requireDevice(request), requestId(request)));
    }

    @GetMapping("/invitations/{token}")
    IdentityService.InvitationRegistrationResult inspectInvitation(@PathVariable String token) {
        return identityService.inspectInvitation(token);
    }

    @PostMapping("/invitations/{token}/accept")
    LoginResponse acceptInvitation(@PathVariable String token, @Valid @RequestBody AcceptInvitationRequest body,
            HttpServletRequest request) {
        return LoginResponse.from(identityService.acceptInvitation(token, body.username(), body.displayName(),
                body.password(), body.email(), body.phone(), requireDevice(request), requestId(request)));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@RequestHeader(name = "Authorization", required = false) String authorization,
            HttpServletRequest request) {
        AuthPrincipal principal = AuthContext.require(request);
        identityService.logout(principal, bearer(authorization), requestId(request));
    }

    @GetMapping("/me")
    UserResponse me(HttpServletRequest request) {
        return UserResponse.from(identityService.me(AuthContext.require(request)));
    }

    @GetMapping("/devices")
    java.util.List<IdentityService.DeviceResult> devices(
            @RequestHeader(name = "Authorization", required = false) String authorization,
            HttpServletRequest request) {
        return identityService.devices(AuthContext.require(request), bearer(authorization));
    }

    @PostMapping("/devices/{deviceId}/remote-logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remoteLogout(@PathVariable UUID deviceId, @Valid @RequestBody ConfirmationRequest body,
            HttpServletRequest request) {
        identityService.revokeDeviceSessions(AuthContext.require(request), deviceId, body.confirmation(),
                requestId(request));
    }

    @PatchMapping("/devices/{deviceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeDevice(@PathVariable UUID deviceId, @Valid @RequestBody DeviceStatusRequest body,
            HttpServletRequest request) {
        identityService.changeDeviceStatus(AuthContext.require(request), deviceId, body.disabled(), body.confirmation(),
                requestId(request));
    }

    @PostMapping("/device-challenges")
    @ResponseStatus(HttpStatus.CREATED)
    IdentityService.ChallengeResult createChallenge(@Valid @RequestBody LoginRequest body,
            HttpServletRequest request) {
        return identityService.createDeviceChallenge(body.tenantCode(), body.username(), body.password(),
                requireDevice(request), requestId(request));
    }

    @PostMapping("/device-challenges/{challengeId}/verify")
    LoginResponse verifyChallenge(@PathVariable UUID challengeId, @Valid @RequestBody VerifyChallengeRequest body,
            HttpServletRequest request) {
        return LoginResponse.from(identityService.verifyDeviceChallenge(challengeId, body.code(), requestId(request)));
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    UserResponse createUser(@Valid @RequestBody CreateUserRequest body, HttpServletRequest request) {
        AuthPrincipal actor = requireAdmin(request);
        return UserResponse.from(identityService.createUser(actor, body.username(), body.displayName(), body.password(),
                requestId(request)));
    }

    @GetMapping("/admin/login-policy")
    IdentityService.LoginPolicy loginPolicy(HttpServletRequest request) {
        return identityService.loginPolicy(requireAdmin(request));
    }

    @PatchMapping("/admin/login-policy")
    IdentityService.LoginPolicy updateLoginPolicy(@Valid @RequestBody LoginPolicyRequest body,
            HttpServletRequest request) {
        return identityService.updateLoginPolicy(requireAdmin(request), body.passwordEnabled(),
                body.emailCodeEnabled(), body.phoneCodeEnabled(), body.invitationRegistrationEnabled(),
                body.openRegistrationEnabled(), requestId(request));
    }

    @GetMapping("/admin/invitations")
    java.util.List<IdentityService.InvitationResult> invitations(HttpServletRequest request) {
        return identityService.invitations(requireAdmin(request));
    }

    @PostMapping("/admin/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    IdentityService.InvitationResult createInvitation(@Valid @RequestBody CreateInvitationRequest body,
            HttpServletRequest request) {
        return identityService.createInvitation(requireAdmin(request), body.username(), body.displayName(),
                body.email(), body.phone(), body.expiresInHours(), body.maxUses(), requestId(request));
    }

    @PostMapping("/admin/invitations/{invitationId}/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeInvitation(@PathVariable UUID invitationId, @Valid @RequestBody ConfirmationRequest body,
            HttpServletRequest request) {
        identityService.revokeInvitation(requireAdmin(request), invitationId, body.confirmation(), requestId(request));
    }

    @DeleteMapping("/users/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disableUser(@PathVariable UUID userId, @Valid @RequestBody LegacyDisableRequest body,
            HttpServletRequest request) {
        identityService.changeLifecycle(requireAdmin(request), userId, "DEACTIVATE", body.reason(),
                body.confirmation(), requestId(request));
    }

    @GetMapping("/lifecycle/users")
    java.util.List<IdentityService.LifecycleUser> lifecycleUsers(HttpServletRequest request) {
        return identityService.lifecycleUsers(requireAdmin(request));
    }

    @PostMapping("/lifecycle/users/{userId}/transitions")
    IdentityService.LifecycleUser transition(@PathVariable UUID userId,
            @Valid @RequestBody LifecycleTransitionRequest body, HttpServletRequest request) {
        return identityService.changeLifecycle(requireAdmin(request), userId, body.action(), body.reason(),
                body.confirmation(), body.idempotencyKey(), requestId(request));
    }

    @PostMapping("/lifecycle/users/{userId}/role")
    IdentityService.LifecycleUser changeRole(@PathVariable UUID userId,
            @Valid @RequestBody TenantRoleRequest body, HttpServletRequest request) {
        return identityService.changeTenantRole(requireAdmin(request), userId, body.role(), body.confirmation(),
                requestId(request));
    }

    @GetMapping("/lifecycle/handoffs")
    java.util.List<IdentityService.HandoffResult> handoffs(HttpServletRequest request) {
        return identityService.handoffs(requireAdmin(request));
    }

    @PostMapping("/lifecycle/handoffs")
    @ResponseStatus(HttpStatus.CREATED)
    IdentityService.HandoffResult requestHandoff(@Valid @RequestBody HandoffRequest body,
            HttpServletRequest request) {
        return identityService.requestHandoff(requireAdmin(request), body.departingUserId(), body.recipientUserId(),
                body.reason(), body.confirmation(), requestId(request));
    }

    @PostMapping("/lifecycle/handoffs/{handoffId}/approve")
    IdentityService.HandoffResult approveHandoff(@PathVariable UUID handoffId,
            @Valid @RequestBody ConfirmationRequest body, HttpServletRequest request) {
        return identityService.approveHandoff(requireAdmin(request), handoffId, body.confirmation(), requestId(request));
    }

    private AuthPrincipal requireAdmin(HttpServletRequest request) {
        AuthPrincipal principal = AuthContext.require(request);
        if (!principal.isTenantAdmin()) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN, "需要企业管理员权限");
        }
        return principal;
    }

    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(com.haochat.shared.api.RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }

    private String bearer(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ") ? authorization.substring(7).trim() : "";
    }

    private IdentityService.DeviceDescriptor device(HttpServletRequest request) {
        String identifier = request.getHeader("X-HaoChat-Device-Id");
        if (identifier == null || identifier.isBlank()) {
            return null;
        }
        return requireDevice(request);
    }

    private IdentityService.DeviceDescriptor requireDevice(HttpServletRequest request) {
        return new IdentityService.DeviceDescriptor(request.getHeader("X-HaoChat-Device-Id"),
                request.getHeader("X-HaoChat-Device-Name"), request.getHeader("X-HaoChat-Device-Platform"));
    }

    public record BootstrapRequest(
            @NotBlank @Pattern(regexp = "[a-z0-9][a-z0-9_-]{2,63}") String tenantCode,
            @NotBlank @Size(max = 200) String tenantName,
            @NotBlank @Size(max = 120) String username,
            @NotBlank @Size(max = 120) String displayName,
            @NotBlank @Size(min = 12, max = 128) String password) {
    }

    public record LoginRequest(@NotBlank String tenantCode, @NotBlank String username, @NotBlank String password) {
    }

    public record VerificationLoginRequest(
            @NotBlank @Pattern(regexp = "[a-z0-9][a-z0-9_-]{2,63}") String tenantCode,
            @NotBlank @Size(max = 200) String destination,
            @NotBlank @Pattern(regexp = "EMAIL|PHONE") String channel) { }

    public record LoginPolicyRequest(boolean passwordEnabled, boolean emailCodeEnabled, boolean phoneCodeEnabled,
            boolean invitationRegistrationEnabled, boolean openRegistrationEnabled) { }

    public record CreateInvitationRequest(
            @Size(max = 120) String username,
            @Size(max = 120) String displayName,
            @Email @Size(max = 200) String email,
            @Pattern(regexp = "^$|^\\+?[0-9]{6,20}$") @Size(max = 40) String phone,
            @Min(1) @Max(720) int expiresInHours,
            @Min(1) @Max(1000) int maxUses) { }

    public record AcceptInvitationRequest(
            @Size(max = 120) String username,
            @Size(max = 120) String displayName,
            @NotBlank @Size(min = 12, max = 128) String password,
            @Email @Size(max = 200) String email,
            @Pattern(regexp = "^$|^\\+?[0-9]{6,20}$") @Size(max = 40) String phone) { }

    public record RefreshRequest(@NotBlank String refreshToken) {
    }

    public record CreateUserRequest(
            @NotBlank @Size(max = 120) String username,
            @NotBlank @Size(max = 120) String displayName,
            @NotBlank @Size(min = 12, max = 128) String password) {
    }

    public record ConfirmationRequest(@NotBlank @Size(max = 40) String confirmation) { }

    public record DeviceStatusRequest(boolean disabled, @NotBlank @Size(max = 40) String confirmation) { }

    public record VerifyChallengeRequest(@NotBlank @Pattern(regexp = "[0-9]{6}") String code) { }

    public record LifecycleTransitionRequest(@NotBlank @Size(max = 30) String action,
            @NotBlank @Size(min = 2, max = 500) String reason,
            @NotBlank @Size(max = 40) String confirmation,
            @Size(max = 120) String idempotencyKey) { }

    public record HandoffRequest(UUID departingUserId, UUID recipientUserId,
            @NotBlank @Size(min = 2, max = 500) String reason,
            @NotBlank @Size(max = 40) String confirmation) { }

    public record LegacyDisableRequest(@NotBlank @Size(min = 2, max = 500) String reason,
            @NotBlank @Size(max = 40) String confirmation) { }

    public record TenantRoleRequest(@NotBlank @Size(max = 30) String role,
            @NotBlank @Size(max = 40) String confirmation) { }

    public record BootstrapResponse(UUID tenantId, UUID userId) {
    }

    public record LoginResponse(UUID tenantId, UUID userId, String displayName, String role,
            String accessToken, String refreshToken, java.time.Instant accessExpiresAt,
            java.time.Instant refreshExpiresAt) {
        static LoginResponse from(IdentityService.LoginResult result) {
            return new LoginResponse(result.tenantId(), result.userId(), result.displayName(), result.role(),
                    result.tokens().accessToken(), result.tokens().refreshToken(), result.tokens().accessExpiresAt(),
                    result.tokens().refreshExpiresAt());
        }
    }

    public record UserResponse(UUID id, UUID tenantId, String username, String displayName, String status, String role,
            String tenantCode, String tenantName, UUID deviceId, String deviceName, String devicePlatform) {
        static UserResponse from(IdentityService.UserResult result) {
            return new UserResponse(result.id(), result.tenantId(), result.username(), result.displayName(),
                    result.status(), result.role(), result.tenantCode(), result.tenantName(), result.deviceId(),
                    result.deviceName(), result.devicePlatform());
        }
    }
}
