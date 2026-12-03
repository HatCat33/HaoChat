package com.haochat.file.api;

import com.haochat.identity.AuthPrincipal;
import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

public interface SecureFileAccess {

    FileDescriptor require(AuthPrincipal actor, UUID fileId, Permission permission);

    void grantFromConversation(AuthPrincipal actor, UUID fileId, String sourceType, UUID sourceId,
            Collection<UUID> userIds, String requestId);

    void revokeFromConversation(AuthPrincipal actor, String sourceType, UUID sourceId,
            Collection<UUID> userIds, String requestId);

    void grantForApproval(AuthPrincipal actor, UUID fileId, UUID instanceId, Collection<UUID> userIds,
            String requestId);

    enum Permission {
        VIEW_METADATA, PREVIEW, DOWNLOAD, FORWARD,
        EDIT_CONTENT, CREATE_VERSION, RENAME, MOVE, COPY, DELETE, RESTORE, MANAGE_PERMISSIONS, PURGE
    }

    record FileDescriptor(UUID id, String displayName, String mediaType, long sizeBytes, String sha256,
            boolean previewSupported, Set<Permission> permissions, String status, int currentVersion,
            String locationCode, UUID ownerUserId, boolean watermarkEnabled, Instant retentionUntil,
            boolean legalHold, Instant deletedAt, Instant createdAt) { }
}
