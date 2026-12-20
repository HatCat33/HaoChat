package com.haochat.messaging;

import com.haochat.collaboration.MessagePolicyReader;
import com.haochat.file.api.SecureFileAccess;
import com.haochat.identity.AuthPrincipal;
import com.haochat.messaging.api.DirectMessageCollaboration.MessageSnapshot;
import com.haochat.messaging.api.DirectMessageCollaboration;
import com.haochat.shared.audit.AuditLogPort;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Stable application port; database implementation lives in the module infrastructure package. */
public abstract class DirectMessagingService {
    public abstract Conversation open(AuthPrincipal actor, UUID peerUserId, String requestId);

    public abstract List<Conversation> conversations(AuthPrincipal actor);

    public abstract Conversation updatePreference(AuthPrincipal actor, UUID conversationId, boolean pinned, boolean muted,
                String draft, String requestId);

    public abstract List<Message> messages(AuthPrincipal actor, UUID conversationId, long afterSequence, int limit);

    public abstract List<Message> messageContext(AuthPrincipal actor, UUID conversationId, UUID messageId);

    public abstract Message send(AuthPrincipal actor, UUID conversationId, UUID clientMessageId, String content,
                String requestId);

    public abstract Message send(AuthPrincipal actor, UUID conversationId, UUID clientMessageId, String content,
                UUID replyToMessageId, boolean important, String deliveryReason, String requestId);

    public abstract Message edit(AuthPrincipal actor, UUID conversationId, UUID messageId, String content, String requestId);

    public abstract Message recall(AuthPrincipal actor, UUID conversationId, UUID messageId, String requestId);

    public abstract void favorite(AuthPrincipal actor, UUID conversationId, UUID messageId, String requestId);

    public abstract void unfavorite(AuthPrincipal actor, UUID conversationId, UUID messageId, String requestId);

    public abstract Confirmation confirmImportant(AuthPrincipal actor, UUID conversationId, UUID messageId,
                String requestId);

    public abstract Confirmation importantConfirmation(AuthPrincipal actor, UUID conversationId, UUID messageId);

    public List<Favorite> favorites(AuthPrincipal actor, int limit) {
        return favorites(actor, limit, null);
    }

    public abstract List<Favorite> favorites(AuthPrincipal actor, int limit, UUID conversationId);

    public List<SearchHit> search(AuthPrincipal actor, String query, int limit) {
        return search(actor, query, limit, null);
    }

    public abstract List<SearchHit> search(AuthPrincipal actor, String query, int limit, UUID conversationId);

    public abstract int redactExpired(UUID tenantId, Instant cutoff);

    public abstract List<MessageSnapshot> snapshots(AuthPrincipal actor, UUID conversationId, List<UUID> messageIds);

    public abstract UUID sendForwarded(AuthPrincipal actor, UUID conversationId, UUID clientMessageId, String safeContent,
                String requestId);

    public abstract Message sendFile(AuthPrincipal actor, UUID conversationId, UUID clientMessageId, UUID fileId,
                String requestId);

    public abstract Message sendVoice(AuthPrincipal actor, UUID conversationId, UUID clientMessageId, UUID fileId,
                int durationSeconds, String requestId);

    public abstract VoiceHeardReceipt markVoiceHeard(AuthPrincipal actor, UUID conversationId, UUID messageId,
                String requestId);

    public abstract ReadReceipt markRead(AuthPrincipal actor, UUID conversationId, long sequence, String requestId);

    public record Conversation(UUID id, UUID peerUserId, String peerDisplayName, long lastSequence,
                long lastReadSequence, long unreadCount, String latestContent, java.time.Instant latestCreatedAt,
                boolean pinned, boolean muted, String draft, String peerMemberType,
                String peerExternalOrganization, boolean peerBlocked) { }

    public record Message(UUID id, UUID conversationId, UUID senderUserId, UUID clientMessageId, long sequence,
                String messageType, UUID fileId, Integer voiceDurationSeconds, boolean heardByMe,
                UUID replyToMessageId, boolean important,
                java.time.Instant editedAt, java.time.Instant recalledAt, String content,
                java.time.Instant createdAt) { }

    public record VoiceHeardReceipt(UUID messageId, UUID userId, Instant heardAt) { }

    public record ReadReceipt(UUID conversationId, UUID userId, long sequence) { }

    public record Confirmation(UUID messageId, int confirmedCount, int requiredCount, boolean confirmedByMe,
                List<UUID> pendingUserIds) { }

    public record Favorite(UUID messageId, UUID conversationId, UUID senderUserId, String messageType, UUID fileId,
                String content, boolean recalled, Instant favoritedAt) { }

    public record SearchHit(UUID messageId, UUID conversationId, UUID senderUserId, String content,
                Instant createdAt) { }
}
