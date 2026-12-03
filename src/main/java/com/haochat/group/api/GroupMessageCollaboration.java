package com.haochat.group.api;

import com.haochat.identity.AuthPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface GroupMessageCollaboration {
    int redactExpired(UUID tenantId, Instant cutoff);
    List<MessageSnapshot> snapshots(AuthPrincipal actor, UUID groupId, List<UUID> messageIds);
    UUID sendForwarded(AuthPrincipal actor, UUID groupId, UUID clientMessageId, String safeContent,
            String requestId);

    record MessageSnapshot(UUID id, UUID senderUserId, String senderDisplayName, String messageType,
            String safeContent, Instant createdAt) { }
}
