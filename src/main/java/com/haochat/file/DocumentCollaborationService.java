package com.haochat.file;

import com.haochat.file.api.ExternalOfficeAdapter.OfficeSession;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public abstract class DocumentCollaborationService {
    public enum Kind { BINARY, HAOCHAT_RICH_TEXT, HAOCHAT_TABLE, EXTERNAL_OFFICE }
    public enum CenterView { RECENT, MINE, GROUP, BUSINESS_SPACE, FAVORITES, TRASH, SEARCH }
    public enum SubjectType { USER, ROLE, DEPARTMENT, GROUP, BUSINESS_SPACE }
    public record Document(UUID id,String displayName,Kind kind,String status,int currentVersion,String etag,
            String spaceType,UUID spaceId,UUID folderId,String sensitivity,boolean downloadRestricted,
            boolean openWithRestricted,boolean favorite,Set<Permission> permissions,Instant updatedAt){}
    public record Content(UUID fileId,int version,Kind kind,Map<String,Object> content,String etag,Instant savedAt){}
    public record Draft(UUID fileId,int baseVersion,Map<String,Object> content,String idempotencyKey,Instant updatedAt){}
    public record Version(int versionNo,int baseVersion,String saveSource,long sizeBytes,String sha256,
            UUID createdBy,Instant createdAt){}
    public record Folder(UUID id,UUID parentId,String spaceType,UUID spaceId,String name,String status){}
    public record Template(UUID id,String name,Kind kind,Map<String,Object> content,boolean active){}
    public record Grant(UUID fileId,SubjectType subjectType,UUID subjectId,Set<Permission> permissions,
            Instant expiresAt,boolean delegated,String sourceExplanation,Instant revokedAt){}
    public record PermissionExplanation(Permission permission,boolean allowed,String source,String explanation,Instant expiresAt){}
    public record BatchGrant(SubjectType subjectType,UUID subjectId,Set<Permission> permissions,
            Instant expiresAt,boolean delegated){}
    public record DownloadAccess(String ticket,int versionNo,Instant expiresAt){}
    public record BatchItem(UUID fileId,boolean success,String errorCode,String message,Object result){}
    public record BatchResult(UUID batchId,String operation,List<BatchItem> items){}
    public record OpenWithTicket(String ticket,int versionNo,Instant expiresAt,String mediaType,String displayName){}
    public record PurgePreview(UUID fileId,int currentVersion,boolean legalHold,Instant retentionUntil,
            int versionCount,String confirmationToken,Instant expiresAt){}
    public record ExternalShareAuthorization(UUID id,UUID fileId,String approvalReference,String recipientHint,
            String status,Instant expiresAt,String deliveryState){}

    public abstract List<Document> center(AuthPrincipal actor,CenterView view,UUID scopeId,UUID folderId,String query,int limit,String requestId);
    public abstract Folder createFolder(AuthPrincipal actor,String spaceType,UUID spaceId,UUID parentId,String name,String requestId);
    public abstract List<Folder> folders(AuthPrincipal actor,String spaceType,UUID spaceId,UUID parentId);
    public abstract List<Template> templates(AuthPrincipal actor);
    public abstract Template createTemplate(AuthPrincipal actor,String name,Kind kind,Map<String,Object> content,
            String requestId);
    public abstract Document create(AuthPrincipal actor,String name,Kind kind,Map<String,Object> content,UUID templateId,String spaceType,UUID spaceId,UUID folderId,String sensitivity,String idempotencyKey,String requestId);
    public abstract Content content(AuthPrincipal actor,UUID fileId,Integer version,String requestId);
    public abstract Draft saveDraft(AuthPrincipal actor,UUID fileId,int baseVersion,Map<String,Object> content,String idempotencyKey,String requestId);
    public abstract Draft saveDraft(AuthPrincipal actor, UUID fileId, int baseVersion, Map<String, Object> content,
            String idempotencyKey, String expectedDraftKey, String requestId);
    public abstract Draft draft(AuthPrincipal actor,UUID fileId);
    public abstract Content save(AuthPrincipal actor,UUID fileId,int baseVersion,Map<String,Object> content,String saveSource,String idempotencyKey,String requestId);
    public abstract Content save(AuthPrincipal actor, UUID fileId, int baseVersion, Map<String, Object> content,
            String saveSource, String idempotencyKey, String expectedDraftKey, String requestId);
    public abstract List<Version> versions(AuthPrincipal actor,UUID fileId);
    public abstract Content restoreVersion(AuthPrincipal actor, UUID fileId, int sourceVersion,
            String idempotencyKey, String requestId);
    public abstract Content restoreVersion(AuthPrincipal actor, UUID fileId, int sourceVersion,
            Integer expectedVersion, String idempotencyKey, String requestId);
    public abstract Document favorite(AuthPrincipal actor,UUID fileId,boolean favorite,String requestId);
    public abstract Grant grant(AuthPrincipal actor,UUID fileId,SubjectType subjectType,UUID subjectId,Set<Permission> permissions,Instant expiresAt,boolean delegated,String requestId);
    public abstract Grant revoke(AuthPrincipal actor,UUID fileId,SubjectType subjectType,UUID subjectId,Set<Permission> permissions,String requestId);
    public abstract List<PermissionExplanation> explain(AuthPrincipal actor,UUID fileId);
    public abstract BatchResult batch(AuthPrincipal actor,String operation,List<UUID> fileIds,UUID targetId,
            BatchGrant grant,String confirmation,String requestId);
    public abstract Document classify(AuthPrincipal actor,UUID fileId,String sensitivity,boolean downloadRestricted,
            boolean openWithRestricted,boolean watermarkEnabled,String requestId);
    public abstract OpenWithTicket openWith(AuthPrincipal actor,UUID fileId,String requestId);
    public abstract Document transferOwnership(AuthPrincipal actor,UUID fileId,UUID newOwnerUserId,
            String confirmation,String requestId);
    public abstract PurgePreview purgePreview(AuthPrincipal actor,UUID fileId,String requestId);
    public abstract void purge(AuthPrincipal actor,UUID fileId,String confirmationToken,String confirmation,String requestId);
    public abstract ExternalShareAuthorization authorizeExternalShare(AuthPrincipal actor,UUID fileId,
            String approvalReference,String recipientHint,Instant expiresAt,String requestId);
    public abstract ExternalShareAuthorization revokeExternalShare(AuthPrincipal actor,UUID fileId,UUID shareId,
            String confirmation,String requestId);
    public abstract OfficeSession officeSession(AuthPrincipal actor,UUID fileId,String requestId);
}
