package com.haochat.group;

import com.haochat.group.GroupService.GroupRole;
import com.haochat.group.GroupService.MemberListVisibility;
import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/groups")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @GetMapping
    List<GroupService.GroupSummary> groups(HttpServletRequest request) {
        return groupService.groups(principal(request));
    }

    @GetMapping("/search/messages")
    List<GroupService.GroupSearchHit> searchMessages(@RequestParam @NotBlank @Size(max = 100) String query,
            @RequestParam(defaultValue = "50") int limit, HttpServletRequest request) {
        return groupService.searchMessages(principal(request), query, limit);
    }

    @GetMapping("/favorites")
    List<GroupService.GroupFavorite> favorites(@RequestParam(defaultValue = "100") int limit,
            HttpServletRequest request) {
        return groupService.favorites(principal(request), limit);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    GroupService.GroupSummary create(@Valid @RequestBody CreateGroupRequest body, HttpServletRequest request) {
        return groupService.create(principal(request), body.name(), body.memberIds(), requestId(request));
    }

    @GetMapping("/{groupId}/members")
    List<GroupService.Member> members(@PathVariable UUID groupId, HttpServletRequest request) {
        return groupService.members(principal(request), groupId);
    }

    @PostMapping("/{groupId}/members")
    List<GroupService.Member> invite(@PathVariable UUID groupId, @Valid @RequestBody MemberIdsRequest body,
            HttpServletRequest request) {
        return groupService.invite(principal(request), groupId, body.userIds(), requestId(request));
    }

    @DeleteMapping("/{groupId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID groupId, @PathVariable UUID userId, HttpServletRequest request) {
        groupService.remove(principal(request), groupId, userId, requestId(request));
    }

    @PutMapping("/{groupId}/members/{userId}/role")
    GroupService.Member changeRole(@PathVariable UUID groupId, @PathVariable UUID userId,
            @Valid @RequestBody RoleRequest body, HttpServletRequest request) {
        return groupService.changeRole(principal(request), groupId, userId, body.role(), requestId(request));
    }

    @PostMapping("/{groupId}/transfer-owner")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void transferOwner(@PathVariable UUID groupId, @Valid @RequestBody TransferOwnerRequest body,
            HttpServletRequest request) {
        groupService.transferOwner(principal(request), groupId, body.newOwnerUserId(), requestId(request));
    }

    @PostMapping("/{groupId}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void leave(@PathVariable UUID groupId, HttpServletRequest request) {
        groupService.leave(principal(request), groupId, requestId(request));
    }

    @PostMapping("/{groupId}/dissolve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void dissolve(@PathVariable UUID groupId, @Valid @RequestBody DissolveRequest body,
            HttpServletRequest request) {
        groupService.dissolve(principal(request), groupId, body.confirmation(), requestId(request));
    }

    @GetMapping("/{groupId}/messages")
    List<GroupService.GroupMessage> messages(@PathVariable UUID groupId,
            @RequestParam(defaultValue = "0") @PositiveOrZero long afterSequence,
            @RequestParam(defaultValue = "100") int limit, HttpServletRequest request) {
        return groupService.messages(principal(request), groupId, afterSequence, limit);
    }

    @PostMapping("/{groupId}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    GroupService.GroupMessage send(@PathVariable UUID groupId, @Valid @RequestBody SendMessageRequest body,
            HttpServletRequest request) {
        return groupService.send(principal(request), groupId, body.clientMessageId(), body.content(),
                body.mentionAll(), body.mentionedUserIds(), body.replyToMessageId(), body.important(),
                requestId(request));
    }

    @PostMapping("/{groupId}/file-messages")
    @ResponseStatus(HttpStatus.CREATED)
    GroupService.GroupMessage sendFile(@PathVariable UUID groupId,
            @Valid @RequestBody SendFileMessageRequest body, HttpServletRequest request) {
        return groupService.sendFile(principal(request), groupId, body.clientMessageId(), body.fileId(),
                requestId(request));
    }

    @PostMapping("/{groupId}/read")
    GroupService.ReadReceipt markRead(@PathVariable UUID groupId, @Valid @RequestBody ReadRequest body,
            HttpServletRequest request) {
        return groupService.markRead(principal(request), groupId, body.sequence(), requestId(request));
    }

    @PatchMapping("/{groupId}/messages/{messageId}")
    GroupService.GroupMessage editMessage(@PathVariable UUID groupId, @PathVariable UUID messageId,
            @Valid @RequestBody EditMessageRequest body, HttpServletRequest request) {
        return groupService.editMessage(principal(request), groupId, messageId, body.content(), requestId(request));
    }

    @PostMapping("/{groupId}/messages/{messageId}/recall")
    GroupService.GroupMessage recallMessage(@PathVariable UUID groupId, @PathVariable UUID messageId,
            HttpServletRequest request) {
        return groupService.recallMessage(principal(request), groupId, messageId, requestId(request));
    }

    @PostMapping("/{groupId}/messages/{messageId}/favorite")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void favoriteMessage(@PathVariable UUID groupId, @PathVariable UUID messageId, HttpServletRequest request) {
        groupService.favoriteMessage(principal(request), groupId, messageId, requestId(request));
    }

    @DeleteMapping("/{groupId}/messages/{messageId}/favorite")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unfavoriteMessage(@PathVariable UUID groupId, @PathVariable UUID messageId, HttpServletRequest request) {
        groupService.unfavoriteMessage(principal(request), groupId, messageId, requestId(request));
    }

    @PostMapping("/{groupId}/messages/{messageId}/confirm")
    GroupService.ImportantConfirmation confirmImportant(@PathVariable UUID groupId, @PathVariable UUID messageId,
            HttpServletRequest request) {
        return groupService.confirmImportant(principal(request), groupId, messageId, requestId(request));
    }

    @GetMapping("/{groupId}/messages/{messageId}/confirmations")
    GroupService.ImportantConfirmation importantConfirmations(@PathVariable UUID groupId,
            @PathVariable UUID messageId, HttpServletRequest request) {
        return groupService.importantConfirmation(principal(request), groupId, messageId);
    }

    @PutMapping("/{groupId}/profile")
    GroupService.GroupSummary updateProfile(@PathVariable UUID groupId,
            @Valid @RequestBody ProfileRequest body, HttpServletRequest request) {
        return groupService.updateProfile(principal(request), groupId, body.name(), body.description(),
                requestId(request));
    }

    @PutMapping("/{groupId}/policy")
    GroupService.GroupSummary updatePolicy(@PathVariable UUID groupId,
            @Valid @RequestBody PolicyRequest body, HttpServletRequest request) {
        return groupService.updatePolicy(principal(request), groupId, body.muteAll(), body.memberListVisibility(),
                body.confirmation(), requestId(request));
    }

    @PutMapping("/{groupId}/members/{userId}/mute")
    GroupService.Member updateMemberMute(@PathVariable UUID groupId, @PathVariable UUID userId,
            @Valid @RequestBody MemberMuteRequest body, HttpServletRequest request) {
        return groupService.updateMemberMute(principal(request), groupId, userId, body.mutedUntil(),
                body.confirmation(), requestId(request));
    }

    @PutMapping("/{groupId}/preference")
    GroupService.GroupSummary updatePreference(@PathVariable UUID groupId,
            @Valid @RequestBody PreferenceRequest body, HttpServletRequest request) {
        return groupService.updatePreference(principal(request), groupId, body.pinned(), body.muted(), body.draft(),
                requestId(request));
    }

    @GetMapping("/{groupId}/announcements/latest")
    GroupService.Announcement latestAnnouncement(@PathVariable UUID groupId, HttpServletRequest request) {
        return groupService.latestAnnouncement(principal(request), groupId);
    }

    @PostMapping("/{groupId}/announcements")
    @ResponseStatus(HttpStatus.CREATED)
    GroupService.Announcement publishAnnouncement(@PathVariable UUID groupId,
            @Valid @RequestBody AnnouncementRequest body, HttpServletRequest request) {
        return groupService.publishAnnouncement(principal(request), groupId, body.content(), requestId(request));
    }

    @PostMapping("/{groupId}/announcements/{announcementId}/confirm")
    GroupService.Announcement confirmAnnouncement(@PathVariable UUID groupId,
            @PathVariable UUID announcementId, HttpServletRequest request) {
        return groupService.confirmAnnouncement(principal(request), groupId, announcementId, requestId(request));
    }

    private AuthPrincipal principal(HttpServletRequest request) {
        return AuthContext.require(request);
    }

    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }

    public record CreateGroupRequest(@NotBlank @Size(max = 120) String name,
            @NotEmpty @Size(max = 499) List<@NotNull UUID> memberIds) { }
    public record MemberIdsRequest(@NotEmpty @Size(max = 499) List<@NotNull UUID> userIds) { }
    public record RoleRequest(@NotNull GroupRole role) { }
    public record TransferOwnerRequest(@NotNull UUID newOwnerUserId) { }
    public record DissolveRequest(@NotBlank String confirmation) { }
    public static final class SendMessageRequest {
        @NotNull
        private UUID clientMessageId;
        @NotBlank
        @Size(max = 4000)
        private String content;
        private boolean mentionAll;
        @Size(max = 499)
        private List<@NotNull UUID> mentionedUserIds = List.of();
        private UUID replyToMessageId;
        private boolean important;

        public SendMessageRequest() { }

        public UUID clientMessageId() { return clientMessageId; }
        public void setClientMessageId(UUID clientMessageId) { this.clientMessageId = clientMessageId; }
        public String content() { return content; }
        public void setContent(String content) { this.content = content; }
        public boolean mentionAll() { return mentionAll; }
        public void setMentionAll(boolean mentionAll) { this.mentionAll = mentionAll; }
        public List<UUID> mentionedUserIds() { return mentionedUserIds == null ? List.of() : mentionedUserIds; }
        public void setMentionedUserIds(List<UUID> mentionedUserIds) {
            this.mentionedUserIds = mentionedUserIds == null ? List.of() : mentionedUserIds;
        }
        public UUID replyToMessageId() { return replyToMessageId; }
        public void setReplyToMessageId(UUID replyToMessageId) { this.replyToMessageId = replyToMessageId; }
        public boolean important() { return important; }
        public void setImportant(boolean important) { this.important = important; }
    }
    public record EditMessageRequest(@NotBlank @Size(max = 4000) String content) { }
    public record ReadRequest(@PositiveOrZero long sequence) { }
    public record SendFileMessageRequest(@NotNull UUID clientMessageId, @NotNull UUID fileId) { }
    public record ProfileRequest(@NotBlank @Size(max = 120) String name,
            @NotNull @Size(max = 500) String description) { }
    public record PolicyRequest(boolean muteAll, @NotNull MemberListVisibility memberListVisibility,
            @NotBlank String confirmation) { }
    public record MemberMuteRequest(Instant mutedUntil, @NotBlank String confirmation) { }
    public record PreferenceRequest(boolean pinned, boolean muted,
            @NotNull @Size(max = 4000) String draft) { }
    public record AnnouncementRequest(@NotBlank @Size(max = 2000) String content) { }
}
