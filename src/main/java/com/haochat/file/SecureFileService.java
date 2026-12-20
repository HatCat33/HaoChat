package com.haochat.file;

import com.haochat.file.api.SecureFileAccess;
import com.haochat.file.api.SecureFileAccess.FileDescriptor;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.TokenHasher;
import com.haochat.shared.audit.AuditLogPort;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Stable application port; database implementation lives in the module infrastructure package. */
public abstract class SecureFileService {
    public abstract FileDescriptor upload(AuthPrincipal actor, MultipartFile upload, String requestId);

    public abstract FileDescriptor require(AuthPrincipal actor, UUID fileId, Permission permission);

    public abstract FileDescriptor metadata(AuthPrincipal actor, UUID fileId, String requestId);

    public abstract List<FileLibraryItem> library(AuthPrincipal actor, String requestedStatus, String requestId);

    public abstract List<FileLibraryItem> search(AuthPrincipal actor, String query, String requestId);

    public abstract List<FileVersion> versions(AuthPrincipal actor, UUID fileId, String requestId);

    public abstract FileDescriptor uploadVersion(AuthPrincipal actor, UUID fileId, MultipartFile upload, String requestId);

    public abstract FileDescriptor restoreVersion(AuthPrincipal actor, UUID fileId, int sourceVersion, String requestId);

    public abstract FileDescriptor rename(AuthPrincipal actor, UUID fileId, String displayName, String requestId);

    public abstract FileDescriptor move(AuthPrincipal actor, UUID fileId, String locationCode, String requestId);

    public abstract FileDescriptor copy(AuthPrincipal actor, UUID fileId, String displayName, String locationCode,
                String requestId);

    public abstract void softDelete(AuthPrincipal actor, UUID fileId, String confirmation, String requestId);

    public abstract FileDescriptor restore(AuthPrincipal actor, UUID fileId, String requestId);

    public abstract void purge(AuthPrincipal actor, UUID fileId, String confirmation, String requestId);

    public abstract FileDescriptor protect(AuthPrincipal actor, UUID fileId, Instant retentionUntil, boolean legalHold,
                boolean watermarkEnabled, String requestId);

    public abstract FileDescriptor grantManual(AuthPrincipal actor, UUID fileId, UUID userId,
                Collection<Permission> requestedPermissions, String requestId);

    public abstract void revokeManual(AuthPrincipal actor, UUID fileId, UUID userId,
                Collection<Permission> requestedPermissions, String requestId);

    public abstract FilePolicy policy(AuthPrincipal actor);

    public abstract FilePolicy updatePolicy(AuthPrincipal actor, boolean externalSharingEnabled, boolean watermarkEnabled,
                String requestId);

    public abstract FilePolicy updatePolicy(AuthPrincipal actor, boolean externalSharingEnabled, boolean watermarkEnabled,
                int retentionDays, boolean dynamicWatermarkEnabled, boolean externalOfficeEnabled,
                String externalOfficeAdapter, String requestId);

    public abstract void grantFromConversation(AuthPrincipal actor, UUID fileId, String sourceType, UUID sourceId,
                Collection<UUID> requestedUserIds, String requestId);

    public abstract void revokeFromConversation(AuthPrincipal actor, String sourceType, UUID sourceId,
                Collection<UUID> requestedUserIds, String requestId);

    public abstract void grantForApproval(AuthPrincipal actor, UUID fileId, UUID instanceId,
                Collection<UUID> requestedUserIds, String requestId);

    public abstract AccessTicket issueTicket(AuthPrincipal actor, UUID fileId, Permission action, String requestId);

    public abstract AccessTicket issueTicket(AuthPrincipal actor, UUID fileId, Permission action, Integer versionNo,
                String requestId);

    public abstract FileContent content(AuthPrincipal actor, UUID fileId, Permission action, String ticket, String requestId);

    public record AccessTicket(String ticket, Permission action, int versionNo, Instant expiresAt) { }

    public record FileContent(String displayName, String mediaType, byte[] bytes, String watermark) { }

    public record FileVersion(int versionNo, String mediaType, long sizeBytes, String sha256, UUID createdBy,
                Integer sourceVersion, Instant createdAt) { }

    public record FileLibraryItem(UUID id, String displayName, String mediaType, long sizeBytes, String status,
                int currentVersion, String locationCode, Instant deletedAt, Instant createdAt, boolean canRestore) { }

    public record FilePolicy(boolean externalSharingEnabled, boolean watermarkEnabled, int retentionDays,
                boolean dynamicWatermarkEnabled, boolean externalOfficeEnabled, String externalOfficeAdapter,
                Instant updatedAt) { }
}
