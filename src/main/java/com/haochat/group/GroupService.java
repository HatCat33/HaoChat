package com.haochat.group;

import com.haochat.collaboration.MessagePolicyReader;
import com.haochat.file.api.SecureFileAccess;
import com.haochat.group.api.GroupMessageCollaboration.MessageSnapshot;
import com.haochat.group.api.GroupMessageCollaboration;
import com.haochat.identity.AuthPrincipal;
import com.haochat.messaging.api.RealtimePublisher;
import com.haochat.notification.api.NotificationPublisher;
import com.haochat.shared.audit.AuditLogPort;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Stable application port; database implementation lives in the module infrastructure package. */
public abstract class GroupService {
    public abstract GroupSummary create(AuthPrincipal actor, String name, List<UUID> requestedMemberIds, String requestId);

    public abstract List<GroupSummary> groups(AuthPrincipal actor);

    public abstract List<Member> members(AuthPrincipal actor, UUID groupId);

    public abstract List<Member> invite(AuthPrincipal actor, UUID groupId, List<UUID> requestedUserIds, String requestId);

    public abstract void remove(AuthPrincipal actor, UUID groupId, UUID userId, String requestId);

    public abstract Member changeRole(AuthPrincipal actor, UUID groupId, UUID userId, GroupRole newRole, String requestId);

    public abstract void transferOwner(AuthPrincipal actor, UUID groupId, UUID newOwnerUserId, String requestId);

    public abstract void leave(AuthPrincipal actor, UUID groupId, String requestId);

    public abstract void dissolve(AuthPrincipal actor, UUID groupId, String confirmation, String requestId);

    public abstract List<GroupMessage> messages(AuthPrincipal actor, UUID groupId, long afterSequence, int limit);

    public abstract GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
                String requestId);

    public abstract GroupMessage sendFile(AuthPrincipal actor, UUID groupId, UUID clientMessageId, UUID fileId,
                String requestId);

    public abstract GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
                boolean mentionAll, List<UUID> requestedMentionUserIds, String requestId);

    public abstract GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
                boolean mentionAll, List<UUID> requestedMentionUserIds, UUID replyToMessageId, boolean important,
                String requestId);

    public abstract GroupMessage editMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String content,
                String requestId);

    public abstract GroupMessage recallMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String requestId);

    public abstract void favoriteMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String requestId);

    public abstract void unfavoriteMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String requestId);

    public abstract ImportantConfirmation confirmImportant(AuthPrincipal actor, UUID groupId, UUID messageId,
                String requestId);

    public abstract ImportantConfirmation importantConfirmation(AuthPrincipal actor, UUID groupId, UUID messageId);

    public abstract List<GroupSearchHit> searchMessages(AuthPrincipal actor, String query, int limit);

    public abstract List<GroupFavorite> favorites(AuthPrincipal actor, int limit);

    public abstract int redactExpired(UUID tenantId, Instant cutoff);

    public abstract List<MessageSnapshot> snapshots(AuthPrincipal actor, UUID groupId, List<UUID> messageIds);

    public abstract UUID sendForwarded(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String safeContent,
                String requestId);

    public abstract ReadReceipt markRead(AuthPrincipal actor, UUID groupId, long sequence, String requestId);

    public abstract GroupSummary updateProfile(AuthPrincipal actor, UUID groupId, String name, String description,
                String requestId);

    public abstract GroupSummary updatePolicy(AuthPrincipal actor, UUID groupId, boolean muteAll,
                MemberListVisibility memberListVisibility, String confirmation, String requestId);

    public abstract Member updateMemberMute(AuthPrincipal actor, UUID groupId, UUID userId, Instant mutedUntil,
                String confirmation, String requestId);

    public abstract GroupSummary updatePreference(AuthPrincipal actor, UUID groupId, boolean pinned, boolean muted,
                String draft, String requestId);

    public abstract Announcement publishAnnouncement(AuthPrincipal actor, UUID groupId, String content, String requestId);

    public abstract Announcement latestAnnouncement(AuthPrincipal actor, UUID groupId);

    public abstract Announcement confirmAnnouncement(AuthPrincipal actor, UUID groupId, UUID announcementId,
                String requestId);

    public enum GroupRole { OWNER, ADMIN, MEMBER }

    public enum MemberListVisibility { ALL_MEMBERS, MANAGERS_ONLY }

    public record GroupSummary(UUID id, String name, String description, GroupRole role, int memberCount,
                long lastSequence, long lastReadSequence, long unreadCount, String latestContent, Instant latestCreatedAt,
                boolean muteAll, MemberListVisibility memberListVisibility, boolean pinned, boolean muted, String draft) { }

    public record Member(UUID userId, String username, String displayName, GroupRole role, Instant mutedUntil,
                Instant joinedAt) { }

    public record GroupMessage(UUID id, UUID groupId, UUID senderUserId, String senderDisplayName,
                UUID clientMessageId, long sequence, String messageType, UUID fileId, boolean mentionAll,
                List<UUID> mentionedUserIds, UUID replyToMessageId, boolean important, Instant editedAt,
                Instant recalledAt, String content, Instant createdAt) { }

    public record ReadReceipt(UUID groupId, UUID userId, long sequence) { }

    public record Announcement(UUID id, UUID groupId, String content, UUID publishedBy,
                String publishedByDisplayName, Instant publishedAt, int confirmedCount, boolean confirmedByMe) { }

    public record ImportantConfirmation(UUID messageId, int confirmedCount, int requiredCount,
                boolean confirmedByMe, List<UUID> pendingUserIds) { }

    public record GroupSearchHit(UUID messageId, UUID groupId, UUID senderUserId, String content,
                Instant createdAt) { }

    public record GroupFavorite(UUID messageId, UUID groupId, UUID senderUserId, String messageType, UUID fileId,
                String content, boolean recalled, Instant favoritedAt) { }
}
