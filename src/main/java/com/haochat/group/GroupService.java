package com.haochat.group;

import com.fasterxml.jackson.annotation.JsonInclude;

import com.haochat.collaboration.MessagePolicyReader;
import com.haochat.file.api.SecureFileAccess;
import com.haochat.group.api.GroupMessageCollaboration.MessageSnapshot;
import com.haochat.group.api.GroupMessageCollaboration;
import com.haochat.identity.AuthPrincipal;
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
    public abstract GroupSummary create(AuthPrincipal actor, String name, List<UUID> requestedMemberIds,
                GroupType groupType, String templateKey, String requestId);

    public GroupSummary create(AuthPrincipal actor, String name, List<UUID> requestedMemberIds, String requestId) {
        return create(actor, name, requestedMemberIds, GroupType.STANDARD, null, requestId);
    }

    public abstract List<GroupTemplate> templates(AuthPrincipal actor);

    public abstract GroupTemplate upsertTemplate(AuthPrincipal actor, String templateKey, String name,
                GroupType groupType, String description, boolean muteAll,
                MemberListVisibility memberListVisibility, boolean active, String requestId);

    public abstract List<GroupSummary> groups(AuthPrincipal actor);

    public abstract List<Member> members(AuthPrincipal actor, UUID groupId);

    public abstract List<Member> invite(AuthPrincipal actor, UUID groupId, List<UUID> requestedUserIds, String requestId);

    public abstract void remove(AuthPrincipal actor, UUID groupId, UUID userId, String requestId);

    public abstract Member changeRole(AuthPrincipal actor, UUID groupId, UUID userId, GroupRole newRole, String requestId);

    public abstract void transferOwner(AuthPrincipal actor, UUID groupId, UUID newOwnerUserId, String requestId);

    public abstract void leave(AuthPrincipal actor, UUID groupId, String requestId);

    public abstract void dissolve(AuthPrincipal actor, UUID groupId, String confirmation, String requestId);

    public abstract List<GroupMessage> messages(AuthPrincipal actor, UUID groupId, long afterSequence, int limit);

    public abstract List<GroupMessage> messageContext(AuthPrincipal actor, UUID groupId, UUID messageId);

    public abstract GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
                String requestId);

    public abstract GroupMessage sendFile(AuthPrincipal actor, UUID groupId, UUID clientMessageId, UUID fileId,
                String requestId);

    public abstract GroupMessage sendVoice(AuthPrincipal actor, UUID groupId, UUID clientMessageId, UUID fileId,
                int durationSeconds, String requestId);

    public abstract VoiceHeardReceipt markVoiceHeard(AuthPrincipal actor, UUID groupId, UUID messageId,
                String requestId);

    public abstract GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
                boolean mentionAll, List<UUID> requestedMentionUserIds, String requestId);

    public abstract GroupMessage send(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String content,
                boolean mentionAll, List<UUID> requestedMentionUserIds, UUID replyToMessageId, boolean important,
                String deliveryReason, String requestId);

    public abstract GroupMessage editMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String content,
                String requestId);

    public abstract GroupMessage recallMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String requestId);

    public abstract void favoriteMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String requestId);

    public abstract void unfavoriteMessage(AuthPrincipal actor, UUID groupId, UUID messageId, String requestId);

    public abstract ImportantConfirmation confirmImportant(AuthPrincipal actor, UUID groupId, UUID messageId,
                String requestId);

    public abstract ImportantConfirmation importantConfirmation(AuthPrincipal actor, UUID groupId, UUID messageId);

    public List<GroupSearchHit> searchMessages(AuthPrincipal actor, String query, int limit) {
        return searchMessages(actor, query, limit, null);
    }

    public abstract List<GroupSearchHit> searchMessages(AuthPrincipal actor, String query, int limit, UUID groupId);

    public List<GroupFavorite> favorites(AuthPrincipal actor, int limit) {
        return favorites(actor, limit, null);
    }

    public abstract List<GroupFavorite> favorites(AuthPrincipal actor, int limit, UUID groupId);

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

    public abstract List<GroupPoll> polls(AuthPrincipal actor, UUID groupId);

    public abstract GroupWorkspaceSummary workspaceSummary(AuthPrincipal actor, UUID groupId);

    public abstract GroupPoll createPoll(AuthPrincipal actor, UUID groupId, String title, String description,
            PollType pollType, int maxChoices, boolean anonymous, Instant closesAt, List<String> options,
            String requestId);

    public abstract GroupPoll createPoll(AuthPrincipal actor, UUID groupId, String title, String description,
            PollType pollType, int maxChoices, boolean anonymous, Instant closesAt, List<String> options,
            PollResultVisibility resultVisibility, String requestId);

    public abstract GroupPoll votePoll(AuthPrincipal actor, UUID groupId, UUID pollId, List<UUID> optionIds,
            String requestId);

    public abstract GroupPoll closePoll(AuthPrincipal actor, UUID groupId, UUID pollId, String confirmation,
            String requestId);

    public abstract List<GroupCheckIn> checkIns(AuthPrincipal actor, UUID groupId);

    public abstract GroupCheckIn createCheckIn(AuthPrincipal actor, UUID groupId, String title,
            String purposeNotice, double latitude, double longitude, int radiusMeters, Instant startsAt,
            Instant endsAt, String requestId);

    public abstract GroupCheckIn submitCheckIn(AuthPrincipal actor, UUID groupId, UUID checkInId,
            double latitude, double longitude, double accuracyMeters, boolean purposeAcknowledged, String requestId);

    public abstract GroupCheckIn requestCheckInMakeup(AuthPrincipal actor, UUID groupId, UUID checkInId,
            String reason, String requestId);

    public abstract GroupCheckIn decideCheckInMakeup(AuthPrincipal actor, UUID groupId, UUID checkInId,
            UUID requestIdValue, boolean approve, String decisionNote, String requestId);

    public abstract GroupCheckIn closeCheckIn(AuthPrincipal actor, UUID groupId, UUID checkInId,
            String confirmation, String requestId);

    public abstract String exportCheckInCsv(AuthPrincipal actor, UUID groupId, UUID checkInId, String requestId);

    public abstract List<CollectionTask> collectionTasks(AuthPrincipal actor, UUID groupId);

    public abstract CollectionTask createCollectionTask(AuthPrincipal actor, UUID groupId, String title,
            String description, Instant dueAt, List<CollectionFieldInput> fields, String requestId);

    public abstract CollectionTask submitCollectionTask(AuthPrincipal actor, UUID groupId, UUID taskId,
            Map<String, String> values, String requestId);

    public abstract CollectionTask closeCollectionTask(AuthPrincipal actor, UUID groupId, UUID taskId,
            String confirmation, String requestId);

    public abstract String exportCollectionTaskCsv(AuthPrincipal actor, UUID groupId, UUID taskId,
            String requestId);

    public enum GroupRole { OWNER, ADMIN, MEMBER }

    public enum GroupType { STANDARD, DEPARTMENT, PROJECT, BUSINESS_SPACE }

    public enum MemberListVisibility { ALL_MEMBERS, MANAGERS_ONLY }

    public enum PollType { SINGLE, MULTIPLE }

    public enum PollResultVisibility {
        ALWAYS, AFTER_VOTE, AFTER_CLOSE;

        public boolean visible(boolean votedByMe, boolean ended) {
            return this == ALWAYS || ended || this == AFTER_VOTE && votedByMe;
        }
    }

    public record GroupSummary(UUID id, String name, String description, GroupRole role, int memberCount,
                long lastSequence, long lastReadSequence, long unreadCount, String latestContent, Instant latestCreatedAt,
                boolean muteAll, MemberListVisibility memberListVisibility, boolean pinned, boolean muted, String draft,
                GroupType groupType, String templateKey) { }

    public record GroupTemplate(String templateKey, String name, GroupType groupType, String description,
                boolean muteAll, MemberListVisibility memberListVisibility, boolean active) { }

    public record Member(UUID userId, String username, String displayName, GroupRole role, Instant mutedUntil,
                Instant joinedAt) { }

    public record GroupMessage(UUID id, UUID groupId, UUID senderUserId, String senderDisplayName,
                UUID clientMessageId, long sequence, String messageType, UUID fileId, boolean mentionAll,
                Integer voiceDurationSeconds, boolean heardByMe, List<UUID> mentionedUserIds,
                UUID replyToMessageId, boolean important, Instant editedAt,
                Instant recalledAt, String content, Instant createdAt) { }

    public record VoiceHeardReceipt(UUID messageId, UUID userId, Instant heardAt) { }

    public record ReadReceipt(UUID groupId, UUID userId, long sequence) { }

    public record Announcement(UUID id, UUID groupId, String content, UUID publishedBy,
                String publishedByDisplayName, Instant publishedAt, int confirmedCount, boolean confirmedByMe) { }

    public record ImportantConfirmation(UUID messageId, int confirmedCount, int requiredCount,
                boolean confirmedByMe, List<UUID> pendingUserIds) { }

    public record PollOption(UUID id, String label, int sortOrder,
            @JsonInclude(JsonInclude.Include.ALWAYS) Integer voteCount, boolean selectedByMe) { }

    public record GroupPoll(UUID id, UUID groupId, UUID createdBy, String createdByDisplayName, String title,
            String description, PollType pollType, int maxChoices, boolean anonymous, String status,
            Instant closesAt, Instant closedAt, int participantCount, boolean canManage, List<PollOption> options,
            PollResultVisibility resultVisibility, boolean resultsVisible) { }

    public record CheckInRecord(UUID userId, String displayName, String method, Instant signedAt,
            Double distanceMeters) { }

    public record CheckInMakeupRequest(UUID id, UUID requesterUserId, String requesterDisplayName, String reason,
            String status, String decisionNote, Instant createdAt, Instant decidedAt) { }

    public record GroupCheckIn(UUID id, UUID groupId, UUID createdBy, String createdByDisplayName, String title,
            String purposeNotice, Double latitude, Double longitude, int radiusMeters, String status,
            Instant startsAt, Instant endsAt, Instant closedAt, int signedCount, int memberCount,
            boolean signedByMe, String myMethod, Instant mySignedAt, String myMakeupStatus, boolean canManage,
            List<CheckInRecord> records, List<CheckInMakeupRequest> makeupRequests) { }

    public record CollectionFieldInput(String fieldKey, String label, String fieldType, boolean required) { }

    public record GroupTaskLink(UUID id, String title, Instant endsAt) { }
    public record GroupTaskSummary(int activeCount, int pendingForMeCount, GroupTaskLink latest) { }
    public record GroupWorkspaceSummary(UUID groupId, GroupTaskSummary polls, GroupTaskSummary checkIns,
            GroupTaskSummary collections) { }

    public record CollectionField(UUID id, String fieldKey, String label, String fieldType, boolean required,
            int sortOrder) { }

    public record CollectionSubmission(UUID id, UUID submitterUserId, String submitterDisplayName,
            Map<String, String> values, Instant submittedAt, Instant updatedAt) { }

    public record CollectionTask(UUID id, UUID groupId, UUID createdBy, String createdByDisplayName, String title,
            String description, String status, Instant dueAt, Instant closedAt, int submittedCount, int memberCount,
            boolean canManage, CollectionSubmission mySubmission, List<CollectionField> fields,
            List<CollectionSubmission> submissions) { }

    public record GroupSearchHit(UUID messageId, UUID groupId, UUID senderUserId, String content,
                Instant createdAt) { }

    public record GroupFavorite(UUID messageId, UUID groupId, UUID senderUserId, String messageType, UUID fileId,
                String content, boolean recalled, Instant favoritedAt) { }
}
