package com.haochat.rtc;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/rtc/meetings")
public class RtcMeetingController {
    private final RtcMeetingService service;
    public RtcMeetingController(RtcMeetingService service) { this.service=service; }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    RtcMeetingService.Meeting create(@Valid @RequestBody Create body,HttpServletRequest r){return service.create(actor(r),body.groupId(),body.title(),body.inviteeUserIds(),body.idempotencyKey(),rid(r));}
    @GetMapping("/{id}") RtcMeetingService.Meeting get(@PathVariable UUID id,HttpServletRequest r){return service.get(actor(r),id);}
    @GetMapping List<RtcMeetingService.Meeting> list(@RequestParam UUID groupId,@RequestParam(defaultValue="20") int limit,HttpServletRequest r){return service.groupMeetings(actor(r),groupId,limit);}
    @PostMapping("/{id}/join") RtcMeetingService.Meeting join(@PathVariable UUID id,@Valid @RequestBody Command b,HttpServletRequest r){return service.join(actor(r),id,b.expectedVersion(),b.idempotencyKey(),rid(r));}
    @PostMapping("/{id}/leave") RtcMeetingService.Meeting leave(@PathVariable UUID id,@Valid @RequestBody Command b,HttpServletRequest r){return service.leave(actor(r),id,b.expectedVersion(),b.idempotencyKey(),rid(r));}
    @PostMapping("/{id}/end") RtcMeetingService.Meeting end(@PathVariable UUID id,@Valid @RequestBody ConfirmCommand b,HttpServletRequest r){return service.end(actor(r),id,b.expectedVersion(),b.idempotencyKey(),b.confirmation(),rid(r));}
    @PostMapping("/{id}/invite") RtcMeetingService.Meeting invite(@PathVariable UUID id,@Valid @RequestBody TargetCommand b,HttpServletRequest r){return service.invite(actor(r),id,b.userId(),b.expectedVersion(),b.idempotencyKey(),rid(r));}
    @PostMapping("/{id}/govern") RtcMeetingService.Meeting govern(@PathVariable UUID id,@Valid @RequestBody GovernCommand b,HttpServletRequest r){return service.govern(actor(r),id,b.userId(),b.action(),b.expectedVersion(),b.idempotencyKey(),rid(r));}
    @PostMapping("/{id}/lock") RtcMeetingService.Meeting lock(@PathVariable UUID id,@Valid @RequestBody LockCommand b,HttpServletRequest r){return service.lock(actor(r),id,b.locked(),b.expectedVersion(),b.idempotencyKey(),rid(r));}
    @PostMapping("/{id}/screen-share") RtcMeetingService.Meeting share(@PathVariable UUID id,@Valid @RequestBody ScreenCommand b,HttpServletRequest r){return service.screenShare(actor(r),id,b.enabled(),b.expectedVersion(),b.idempotencyKey(),b.privacyAcknowledged(),rid(r));}
    @PostMapping("/{id}/media-session") RtcMeetingService.MediaSession media(@PathVariable UUID id,@Valid @RequestBody MediaCommand b,HttpServletRequest r){return service.mediaSession(actor(r),id,b.mediaKind(),b.idempotencyKey(),rid(r));}
    @PutMapping("/{id}/self-media") RtcMeetingService.Meeting selfMedia(@PathVariable UUID id,@Valid @RequestBody SelfMediaCommand b,HttpServletRequest r){return service.updateSelfMedia(actor(r),id,b.microphoneMuted(),b.cameraEnabled(),b.expectedVersion(),b.idempotencyKey(),rid(r));}
    private AuthPrincipal actor(HttpServletRequest r){return AuthContext.require(r);} private String rid(HttpServletRequest r){return (String)r.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);}
    public record Create(@NotNull UUID groupId,@NotBlank @Size(max=160) String title,@Size(max=499) List<UUID> inviteeUserIds,@NotBlank @Size(max=120) String idempotencyKey){}
    public record Command(@Min(1) long expectedVersion,@NotBlank @Size(max=120) String idempotencyKey){}
    public record ConfirmCommand(@Min(1) long expectedVersion,@NotBlank @Size(max=120) String idempotencyKey,@NotBlank String confirmation){}
    public record TargetCommand(@NotNull UUID userId,@Min(1) long expectedVersion,@NotBlank @Size(max=120) String idempotencyKey){}
    public record GovernCommand(@NotNull UUID userId,@NotBlank @Size(max=30) String action,@Min(1) long expectedVersion,@NotBlank @Size(max=120) String idempotencyKey){}
    public record LockCommand(boolean locked,@Min(1) long expectedVersion,@NotBlank @Size(max=120) String idempotencyKey){}
    public record ScreenCommand(boolean enabled,boolean privacyAcknowledged,@Min(1) long expectedVersion,@NotBlank @Size(max=120) String idempotencyKey){}
    public record MediaCommand(@NotBlank String mediaKind,@NotBlank @Size(max=120) String idempotencyKey){}
    public record SelfMediaCommand(boolean microphoneMuted,boolean cameraEnabled,@Min(1) long expectedVersion,@NotBlank @Size(max=120) String idempotencyKey){}
}

@RestController
@RequestMapping("/api/v1/admin/enterprise/rtc/meetings")
class RtcMeetingAdminController {
    private final RtcMeetingService service; RtcMeetingAdminController(RtcMeetingService s){service=s;}
    @GetMapping("/policy") RtcMeetingService.Policy policy(HttpServletRequest r){return service.policy(AuthContext.require(r));}
    @PutMapping("/policy") RtcMeetingService.Policy policy(@Valid @RequestBody Policy b,HttpServletRequest r){return service.updatePolicy(AuthContext.require(r),b.enabled(),b.maxParticipants(),b.memberVideoEnabled(),b.screenShareEnabled(),b.recordingEnabled(),b.confirmation(),rid(r));}
    @GetMapping("/audit") List<RtcMeetingService.Meeting> audit(@RequestParam(defaultValue="100") int limit,HttpServletRequest r){return service.audit(AuthContext.require(r),limit);}
    private String rid(HttpServletRequest r){return (String)r.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);}
    record Policy(boolean enabled,@Min(2) @Max(500) int maxParticipants,boolean memberVideoEnabled,boolean screenShareEnabled,boolean recordingEnabled,@NotBlank String confirmation){}
}
