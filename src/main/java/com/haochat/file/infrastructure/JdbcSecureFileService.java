package com.haochat.file.infrastructure;



import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import com.haochat.file.SecureFileService;
import com.haochat.file.api.SecureFileAccess;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.TokenHasher;
import com.haochat.shared.audit.AuditLogPort;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JdbcSecureFileService extends SecureFileService implements SecureFileAccess  {

    private static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final EnumSet<Permission> CONVERSATION_PERMISSIONS = EnumSet.of(
            Permission.VIEW_METADATA, Permission.PREVIEW, Permission.DOWNLOAD, Permission.FORWARD);
    private final JdbcTemplate jdbc;
    private final Path storageRoot;
    private final LocalFileWriter fileWriter;
    private final AuditLogPort auditLog;

    @Autowired
    public JdbcSecureFileService(JdbcTemplate jdbc,
            @Value("${haochat.files.storage-path:target/haochat-files}") String storagePath,
            AuditLogPort auditLog) {
        this.jdbc = jdbc;
        this.storageRoot = Path.of(storagePath).toAbsolutePath().normalize();
        this.fileWriter = new LocalFileWriter(storageRoot);
        this.auditLog = auditLog;
    }

    public JdbcSecureFileService(FilePersistence persistence, String storagePath, AuditLogPort auditLog) {
        this(persistence.jdbc(), storagePath, auditLog);
    }

    @Transactional
    public FileDescriptor upload(AuthPrincipal actor, MultipartFile upload, String requestId) {
        if (upload.isEmpty() || upload.getSize() <= 0) {
            throw badRequest("文件不能为空");
        }
        if (upload.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "单文件不能超过 10 MB");
        }
        String displayName = safeDisplayName(upload.getOriginalFilename());
        Media media = inspect(displayName, upload.getContentType(), upload);
        UUID fileId = UUID.randomUUID();
        String storageName = fileId + ".bin";
        String sha256;
        try {
            sha256 = fileWriter.write(actor.tenantId(), storageName, upload);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "文件存储失败");
        }
        jdbc.update("""
                INSERT INTO stored_files
                    (id, tenant_id, owner_user_id, display_name, storage_name, media_type, size_bytes, sha256,
                     preview_supported)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, fileId, actor.tenantId(), actor.userId(), displayName, storageName, media.type(),
                upload.getSize(), sha256, media.previewSupported());
        jdbc.update("""
                INSERT INTO file_versions
                    (tenant_id, file_id, version_no, storage_name, media_type, size_bytes, sha256, created_by)
                VALUES (?, ?, 1, ?, ?, ?, ?, ?)
                """, actor.tenantId(), fileId, storageName, media.type(), upload.getSize(), sha256, actor.userId());
        for (Permission permission : Permission.values()) {
            grant(actor.tenantId(), fileId, actor.userId(), permission, "OWNER", fileId, actor.userId());
        }
        audit(actor, "FILE_UPLOADED", fileId, requestId);
        return require(actor, fileId, Permission.VIEW_METADATA);
    }

    @Override
    public FileDescriptor require(AuthPrincipal actor, UUID fileId, Permission permission) {
        Integer allowed = jdbc.queryForObject("""
                SELECT COUNT(*) FROM file_permissions p
                JOIN stored_files f ON f.tenant_id = p.tenant_id AND f.id = p.file_id
                WHERE p.tenant_id = ? AND p.file_id = ? AND p.user_id = ? AND p.permission = ?
                  AND p.revoked_at IS NULL AND (p.expires_at IS NULL OR p.expires_at > statement_timestamp())
                  AND f.status = 'AVAILABLE'
                """, Integer.class, actor.tenantId(), fileId, actor.userId(), permission.name());
        if (allowed == null || allowed == 0) {
            audit(actor, "FILE_ACCESS_DENIED_" + permission.name(), fileId, null);
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "文件不存在或无权访问");
        }
        if (permission == Permission.DOWNLOAD && Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT download_restricted FROM stored_files WHERE tenant_id = ? AND id = ?",
                Boolean.class, actor.tenantId(), fileId))) {
            audit(actor, "FILE_POLICY_DENIED_DOWNLOAD", fileId, null);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "DOCUMENT_DOWNLOAD_RESTRICTED: 企业策略禁止下载");
        }
        return descriptor(actor, fileId);
    }

    public FileDescriptor metadata(AuthPrincipal actor, UUID fileId, String requestId) {
        FileDescriptor descriptor = require(actor, fileId, Permission.VIEW_METADATA);
        audit(actor, "FILE_METADATA_VIEWED", fileId, requestId);
        return descriptor;
    }

    public List<FileLibraryItem> library(AuthPrincipal actor, String requestedStatus, String requestId) {
        String status = requestedStatus == null ? "AVAILABLE" : requestedStatus.toUpperCase(Locale.ROOT);
        if (!Set.of("AVAILABLE", "DELETED").contains(status)) throw badRequest("文件列表状态无效");
        List<FileLibraryItem> files = jdbc.query("""
                SELECT f.id, f.display_name, f.media_type, f.size_bytes, f.status, f.current_version,
                       f.location_code, f.deleted_at, f.created_at,
                       EXISTS (SELECT 1 FROM file_permissions p WHERE p.tenant_id = f.tenant_id
                           AND p.file_id = f.id AND p.user_id = ? AND p.permission = 'RESTORE'
                           AND p.revoked_at IS NULL
                           AND (p.expires_at IS NULL OR p.expires_at > statement_timestamp())) can_restore
                FROM stored_files f
                WHERE f.tenant_id = ? AND f.owner_user_id = ? AND f.status = ?
                ORDER BY COALESCE(f.deleted_at, f.created_at) DESC, f.id
                """, (rs, row) -> new FileLibraryItem(rs.getObject("id", UUID.class),
                        rs.getString("display_name"), rs.getString("media_type"), rs.getLong("size_bytes"),
                        rs.getString("status"), rs.getInt("current_version"), rs.getString("location_code"),
                        instant(rs, "deleted_at"), rs.getTimestamp("created_at").toInstant(),
                        rs.getBoolean("can_restore")), actor.userId(), actor.tenantId(), actor.userId(), status);
        audit(actor, "FILE_LIBRARY_VIEWED", actor.userId(), requestId);
        return files;
    }

    public List<FileLibraryItem> search(AuthPrincipal actor, String query, String requestId) {
        String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
        List<FileLibraryItem> files = jdbc.query("""
                SELECT DISTINCT f.id, f.display_name, f.media_type, f.size_bytes, f.status, f.current_version,
                       f.location_code, f.deleted_at, f.created_at,
                       EXISTS (SELECT 1 FROM file_permissions restore_permission
                           WHERE restore_permission.tenant_id = f.tenant_id
                             AND restore_permission.file_id = f.id AND restore_permission.user_id = ?
                             AND restore_permission.permission = 'RESTORE'
                             AND restore_permission.revoked_at IS NULL
                             AND (restore_permission.expires_at IS NULL
                                  OR restore_permission.expires_at > statement_timestamp())) can_restore
                FROM stored_files f
                JOIN file_permissions visible ON visible.tenant_id = f.tenant_id AND visible.file_id = f.id
                    AND visible.user_id = ? AND visible.permission = 'VIEW_METADATA'
                    AND visible.revoked_at IS NULL
                    AND (visible.expires_at IS NULL OR visible.expires_at > statement_timestamp())
                WHERE f.tenant_id = ? AND f.status = 'AVAILABLE' AND LOWER(f.display_name) LIKE ?
                ORDER BY f.created_at DESC, f.id
                LIMIT 100
                """, (rs, row) -> new FileLibraryItem(rs.getObject("id", UUID.class),
                        rs.getString("display_name"), rs.getString("media_type"), rs.getLong("size_bytes"),
                        rs.getString("status"), rs.getInt("current_version"), rs.getString("location_code"),
                        instant(rs, "deleted_at"), rs.getTimestamp("created_at").toInstant(),
                        rs.getBoolean("can_restore")), actor.userId(), actor.userId(), actor.tenantId(), pattern);
        audit(actor, "FILE_SEARCHED", actor.userId(), requestId);
        return files;
    }

    public List<FileVersion> versions(AuthPrincipal actor, UUID fileId, String requestId) {
        require(actor, fileId, Permission.VERSION_READ);
        audit(actor, "FILE_VERSIONS_VIEWED", fileId, requestId);
        return jdbc.query("""
                SELECT version_no, media_type, size_bytes, sha256, created_by,
                       COALESCE(source_version, CASE WHEN save_source = 'RESTORE' THEN base_version END) source_version,
                       created_at
                FROM file_versions WHERE tenant_id = ? AND file_id = ? ORDER BY version_no DESC
                """, (rs, row) -> new FileVersion(rs.getInt("version_no"), rs.getString("media_type"),
                        rs.getLong("size_bytes"), rs.getString("sha256"),
                        rs.getObject("created_by", UUID.class), (Integer) rs.getObject("source_version"),
                        rs.getTimestamp("created_at").toInstant()), actor.tenantId(), fileId);
    }

    @Transactional
    public FileDescriptor uploadVersion(AuthPrincipal actor, UUID fileId, MultipartFile upload, String requestId) {
        lockFile(actor, fileId);
        FileDescriptor current = require(actor, fileId, Permission.EDIT_CONTENT);
        require(actor, fileId, Permission.CREATE_VERSION);
        requireBinaryMutation(actor, fileId);
        String displayName = safeDisplayName(upload.getOriginalFilename());
        if (!extension(displayName).equals(extension(current.displayName()))) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "新版本扩展名必须与当前文件一致");
        }
        StoredUpload stored = storeUpload(actor, upload, displayName);
        int version = current.currentVersion() + 1;
        jdbc.update("""
                INSERT INTO file_versions
                    (tenant_id, file_id, version_no, storage_name, media_type, size_bytes, sha256, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, actor.tenantId(), fileId, version, stored.storageName(), stored.media().type(),
                upload.getSize(), stored.sha256(), actor.userId());
        jdbc.update("""
                UPDATE stored_files SET current_version = ?, storage_name = ?, media_type = ?, size_bytes = ?,
                       sha256 = ?, preview_supported = ? WHERE tenant_id = ? AND id = ?
                """, version, stored.storageName(), stored.media().type(), upload.getSize(), stored.sha256(),
                stored.media().previewSupported(), actor.tenantId(), fileId);
        invalidateTickets(actor.tenantId(), fileId);
        audit(actor, "FILE_VERSION_CREATED", fileId, requestId);
        return descriptor(actor, fileId);
    }

    @Transactional
    public FileDescriptor restoreVersion(AuthPrincipal actor, UUID fileId, int sourceVersion, String requestId) {
        lockFile(actor, fileId);
        FileDescriptor current = require(actor, fileId, Permission.CREATE_VERSION);
        require(actor, fileId, Permission.VERSION_RESTORE);
        requireBinaryMutation(actor, fileId);
        VersionStorage source = versionStorage(actor.tenantId(), fileId, sourceVersion);
        int version = current.currentVersion() + 1;
        String storageName = UUID.randomUUID() + ".bin";
        copyStoredFile(actor.tenantId(), source, storageName);
        jdbc.update("""
                INSERT INTO file_versions
                    (tenant_id, file_id, version_no, storage_name, media_type, size_bytes, sha256, created_by,
                     source_version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, actor.tenantId(), fileId, version, storageName, source.mediaType(), source.sizeBytes(),
                source.sha256(), actor.userId(), sourceVersion);
        jdbc.update("""
                UPDATE stored_files SET current_version = ?, storage_name = ?, media_type = ?, size_bytes = ?,
                       sha256 = ?, preview_supported = ? WHERE tenant_id = ? AND id = ?
                """, version, storageName, source.mediaType(), source.sizeBytes(), source.sha256(),
                isPreviewSupported(source.mediaType()), actor.tenantId(), fileId);
        invalidateTickets(actor.tenantId(), fileId);
        audit(actor, "FILE_VERSION_RESTORED", fileId, requestId);
        return descriptor(actor, fileId);
    }

    @Transactional
    public FileDescriptor rename(AuthPrincipal actor, UUID fileId, String displayName, String requestId) {
        lockFile(actor, fileId);
        FileDescriptor current = require(actor, fileId, Permission.RENAME);
        String safeName = safeDisplayName(displayName);
        if (!extension(safeName).equals(extension(current.displayName()))) {
            throw badRequest("重命名不能改变文件扩展名");
        }
        jdbc.update("UPDATE stored_files SET display_name = ? WHERE tenant_id = ? AND id = ?",
                safeName, actor.tenantId(), fileId);
        audit(actor, "FILE_RENAMED", fileId, requestId);
        return descriptor(actor, fileId);
    }

    @Transactional
    public FileDescriptor move(AuthPrincipal actor, UUID fileId, String locationCode, String requestId) {
        lockFile(actor, fileId);
        require(actor, fileId, Permission.MOVE);
        if (!Set.of("CHAT", "PERSONAL", "TEAM").contains(locationCode)) throw badRequest("文件位置无效");
        jdbc.update("UPDATE stored_files SET location_code = ? WHERE tenant_id = ? AND id = ?",
                locationCode, actor.tenantId(), fileId);
        audit(actor, "FILE_MOVED", fileId, requestId);
        return descriptor(actor, fileId);
    }

    @Transactional
    public FileDescriptor copy(AuthPrincipal actor, UUID fileId, String displayName, String locationCode,
            String requestId) {
        lockFile(actor, fileId);
        FileDescriptor source = require(actor, fileId, Permission.COPY);
        requireBinaryMutation(actor, fileId);
        if (!Set.of("CHAT", "PERSONAL", "TEAM").contains(locationCode)) throw badRequest("文件位置无效");
        VersionStorage version = versionStorage(actor.tenantId(), fileId, source.currentVersion());
        UUID copyId = UUID.randomUUID();
        String storageName = copyId + ".bin";
        copyStoredFile(actor.tenantId(), version, storageName);
        String name = safeDisplayName(displayName);
        if (!extension(name).equals(extension(source.displayName()))) {
            throw badRequest("副本扩展名必须与源文件一致");
        }
        jdbc.update("""
                INSERT INTO stored_files
                    (id, tenant_id, owner_user_id, display_name, storage_name, media_type, size_bytes, sha256,
                     preview_supported, location_code, source_file_id, source_version, watermark_enabled,
                     sensitivity, download_restricted, open_with_restricted, retention_until, legal_hold)
                SELECT ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                       sensitivity, download_restricted, open_with_restricted, retention_until, legal_hold
                FROM stored_files WHERE tenant_id = ? AND id = ?
                """, copyId, actor.tenantId(), actor.userId(), name, storageName, version.mediaType(),
                version.sizeBytes(), version.sha256(), isPreviewSupported(version.mediaType()), locationCode,
                fileId, source.currentVersion(), source.watermarkEnabled(), actor.tenantId(), fileId);
        jdbc.update("""
                INSERT INTO file_versions
                    (tenant_id, file_id, version_no, storage_name, media_type, size_bytes, sha256, created_by,
                     source_version)
                VALUES (?, ?, 1, ?, ?, ?, ?, ?, ?)
                """, actor.tenantId(), copyId, storageName, version.mediaType(), version.sizeBytes(),
                version.sha256(), actor.userId(), source.currentVersion());
        for (Permission permission : Permission.values()) {
            grant(actor.tenantId(), copyId, actor.userId(), permission, "OWNER", copyId, actor.userId());
        }
        audit(actor, "FILE_COPIED", copyId, requestId);
        return descriptor(actor, copyId);
    }

    @Transactional
    public void softDelete(AuthPrincipal actor, UUID fileId, String confirmation, String requestId) {
        lockFile(actor, fileId);
        require(actor, fileId, Permission.DELETE);
        if (!"DELETE".equals(confirmation)) throw badRequest("删除文件需要显式确认");
        jdbc.update("UPDATE stored_files SET status = 'DELETED', deleted_at = CURRENT_TIMESTAMP "
                + "WHERE tenant_id = ? AND id = ?", actor.tenantId(), fileId);
        invalidateTickets(actor.tenantId(), fileId);
        audit(actor, "FILE_SOFT_DELETED", fileId, requestId);
    }

    @Transactional
    public FileDescriptor restore(AuthPrincipal actor, UUID fileId, String requestId) {
        lockFile(actor, fileId);
        requireLifecyclePermission(actor, fileId, Permission.RESTORE, "DELETED");
        jdbc.update("UPDATE stored_files SET status = 'AVAILABLE', deleted_at = NULL "
                + "WHERE tenant_id = ? AND id = ?", actor.tenantId(), fileId);
        audit(actor, "FILE_RESTORED", fileId, requestId);
        return descriptor(actor, fileId);
    }

    @Transactional
    public void purge(AuthPrincipal actor, UUID fileId, String confirmation, String requestId) {
        lockFile(actor, fileId);
        FileDescriptor file = requireLifecyclePermission(actor, fileId, Permission.PURGE, "DELETED");
        if (!"PURGE".equals(confirmation)) throw badRequest("彻底删除需要显式确认");
        if (file.legalHold() || file.retentionUntil() != null && file.retentionUntil().isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "文件处于保全或留存期，不能彻底删除");
        }
        audit(actor, "FILE_PURGED", fileId, requestId);
        invalidateTickets(actor.tenantId(), fileId);
        jdbc.update("DELETE FROM file_permissions WHERE tenant_id = ? AND file_id = ?", actor.tenantId(), fileId);
        jdbc.update("UPDATE stored_files SET status = 'PURGED' WHERE tenant_id = ? AND id = ?",
                actor.tenantId(), fileId);
    }

    @Transactional
    public FileDescriptor protect(AuthPrincipal actor, UUID fileId, Instant retentionUntil, boolean legalHold,
            boolean watermarkEnabled, String requestId) {
        if (!actor.isTenantAdmin()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "需要企业管理员权限");
        lockFile(actor, fileId);
        require(actor, fileId, Permission.MANAGE_PERMISSIONS);
        jdbc.update("UPDATE stored_files SET retention_until = ?, legal_hold = ?, watermark_enabled = ? "
                        + "WHERE tenant_id = ? AND id = ?",
                retentionUntil == null ? null : java.sql.Timestamp.from(retentionUntil), legalHold, watermarkEnabled,
                actor.tenantId(), fileId);
        audit(actor, "FILE_PROTECTION_CHANGED", fileId, requestId);
        return descriptor(actor, fileId);
    }

    @Transactional
    public FileDescriptor grantManual(AuthPrincipal actor, UUID fileId, UUID userId,
            Collection<Permission> requestedPermissions, String requestId) {
        lockFile(actor, fileId);
        FileDescriptor actorFile = require(actor, fileId, Permission.MANAGE_PERMISSIONS);
        LinkedHashSet<Permission> permissions = new LinkedHashSet<>(requestedPermissions);
        if (permissions.size() != requestedPermissions.size() || permissions.isEmpty()) {
            throw badRequest("授权权限不能为空或重复");
        }
        if (!actorFile.permissions().containsAll(permissions)) throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "不能授予超过自身的权限");
        FileGrantAuthority.require(jdbc, actor, fileId, permissions, null, false);
        requireActiveUser(actor.tenantId(), userId);
        permissions.forEach(permission -> grant(actor.tenantId(), fileId, userId, permission, "MANUAL", actor.userId(), actor.userId()));
        invalidateTickets(actor.tenantId(), fileId, userId);
        audit(actor, "FILE_PERMISSION_GRANTED", fileId, requestId);
        return descriptor(actor, fileId);
    }

    @Transactional
    public void revokeManual(AuthPrincipal actor, UUID fileId, UUID userId,
            Collection<Permission> requestedPermissions, String requestId) {
        lockFile(actor, fileId);
        require(actor, fileId, Permission.MANAGE_PERMISSIONS);
        LinkedHashSet<Permission> permissions = new LinkedHashSet<>(requestedPermissions);
        if (permissions.isEmpty()) throw badRequest("撤权权限不能为空");
        permissions.forEach(permission -> jdbc.update("""
                DELETE FROM file_permissions WHERE tenant_id = ? AND file_id = ? AND user_id = ?
                  AND permission = ? AND source_type = 'MANUAL'
                """, actor.tenantId(), fileId, userId, permission.name()));
        invalidateTickets(actor.tenantId(), fileId, userId);
        audit(actor, "FILE_PERMISSION_REVOKED", fileId, requestId);
    }

    public FilePolicy policy(AuthPrincipal actor) {
        List<FilePolicy> policies = jdbc.query("""
                SELECT external_sharing_enabled, watermark_enabled, retention_days, dynamic_watermark_enabled,
                       external_office_enabled, external_office_adapter, updated_at
                FROM tenant_file_policies WHERE tenant_id = ?
                """, (rs, row) -> new FilePolicy(rs.getBoolean("external_sharing_enabled"),
                        rs.getBoolean("watermark_enabled"), rs.getInt("retention_days"),
                        rs.getBoolean("dynamic_watermark_enabled"), rs.getBoolean("external_office_enabled"),
                        rs.getString("external_office_adapter"), rs.getTimestamp("updated_at").toInstant()),
                actor.tenantId());
        return policies.isEmpty() ? new FilePolicy(false, true, 30, true, false, "disabled", null)
                : policies.getFirst();
    }

    @Transactional
    public FilePolicy updatePolicy(AuthPrincipal actor, boolean externalSharingEnabled, boolean watermarkEnabled,
            String requestId) {
        FilePolicy current = policy(actor);
        return updatePolicy(actor, externalSharingEnabled, watermarkEnabled, current.retentionDays(),
                current.dynamicWatermarkEnabled(), current.externalOfficeEnabled(), current.externalOfficeAdapter(),
                requestId);
    }

    @Override
    @Transactional
    public FilePolicy updatePolicy(AuthPrincipal actor, boolean externalSharingEnabled, boolean watermarkEnabled,
            int retentionDays, boolean dynamicWatermarkEnabled, boolean externalOfficeEnabled,
            String externalOfficeAdapter, String requestId) {
        if (!actor.isTenantAdmin()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "需要企业管理员权限");
        if (retentionDays < 1 || retentionDays > 3650) throw badRequest("文档保留天数必须在 1 到 3650 之间");
        String adapter = externalOfficeAdapter == null ? "disabled"
                : externalOfficeAdapter.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("disabled", "onlyoffice-compatible", "collabora-compatible").contains(adapter)) {
            throw badRequest("外部 Office 适配器类型无效");
        }
        if (!externalOfficeEnabled) adapter = "disabled";
        jdbc.update("""
                INSERT INTO tenant_file_policies
                    (tenant_id, external_sharing_enabled, watermark_enabled, retention_days,
                     dynamic_watermark_enabled, external_office_enabled, external_office_adapter, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id) DO UPDATE SET external_sharing_enabled = EXCLUDED.external_sharing_enabled,
                    watermark_enabled = EXCLUDED.watermark_enabled, retention_days = EXCLUDED.retention_days,
                    dynamic_watermark_enabled = EXCLUDED.dynamic_watermark_enabled,
                    external_office_enabled = EXCLUDED.external_office_enabled,
                    external_office_adapter = EXCLUDED.external_office_adapter, updated_by = EXCLUDED.updated_by,
                    updated_at = CURRENT_TIMESTAMP
                """, actor.tenantId(), externalSharingEnabled, watermarkEnabled, retentionDays,
                dynamicWatermarkEnabled, externalOfficeEnabled, adapter, actor.userId());
        audit(actor, "TENANT_FILE_POLICY_CHANGED", actor.tenantId(), requestId);
        return policy(actor);
    }

    @Override
    @Transactional
    public void grantFromConversation(AuthPrincipal actor, UUID fileId, String sourceType, UUID sourceId,
            Collection<UUID> requestedUserIds, String requestId) {
        lockFile(actor, fileId);
        require(actor, fileId, Permission.FORWARD);
        if (!Set.of("DIRECT", "GROUP").contains(sourceType)) {
            throw badRequest("文件授权来源无效");
        }
        LinkedHashSet<UUID> userIds = new LinkedHashSet<>(requestedUserIds);
        for (UUID userId : userIds) {
            Integer active = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM identity_user_projection WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE'
                    """, Integer.class, actor.tenantId(), userId);
            if (active == null || active == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "租户内成员不存在");
            }
            for (Permission permission : CONVERSATION_PERMISSIONS) {
                grant(actor.tenantId(), fileId, userId, permission, sourceType, sourceId, actor.userId());
            }
        }
        audit(actor, "FILE_PERMISSIONS_GRANTED", fileId, requestId);
    }

    @Override
    @Transactional
    public void revokeFromConversation(AuthPrincipal actor, String sourceType, UUID sourceId,
            Collection<UUID> requestedUserIds, String requestId) {
        if (!Set.of("DIRECT", "GROUP").contains(sourceType)) {
            throw badRequest("文件授权来源无效");
        }
        LinkedHashSet<UUID> userIds = new LinkedHashSet<>(requestedUserIds);
        if (userIds.isEmpty()) return;
        LinkedHashSet<UUID> fileIds = new LinkedHashSet<>();
        for (UUID userId : userIds) {
            fileIds.addAll(jdbc.queryForList("""
                    SELECT DISTINCT file_id FROM file_permissions
                    WHERE tenant_id = ? AND source_type = ? AND source_id = ? AND user_id = ?
                    """, UUID.class, actor.tenantId(), sourceType, sourceId, userId));
        }
        // Use one lock order across multi-file revocations, before touching any grant rows.
        fileIds.stream().sorted().forEach(fileId -> lockFile(actor, fileId));
        for (UUID userId : userIds) {
            jdbc.update("""
                    DELETE FROM file_permissions
                    WHERE tenant_id = ? AND source_type = ? AND source_id = ? AND user_id = ?
                    """, actor.tenantId(), sourceType, sourceId, userId);
        }
        fileIds.forEach(fileId -> audit(actor, "FILE_PERMISSIONS_REVOKED", fileId, requestId));
    }

    @Override
    @Transactional
    public void grantForApproval(AuthPrincipal actor, UUID fileId, UUID instanceId,
            Collection<UUID> requestedUserIds, String requestId) {
        lockFile(actor, fileId);
        require(actor, fileId, Permission.PREVIEW);
        LinkedHashSet<UUID> userIds = new LinkedHashSet<>(requestedUserIds);
        for (UUID userId : userIds) {
            Integer active = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM identity_user_projection WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE'
                    """, Integer.class, actor.tenantId(), userId);
            if (active == null || active == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "租户内成员不存在");
            }
            grant(actor.tenantId(), fileId, userId, Permission.VIEW_METADATA, "APPROVAL", instanceId, actor.userId());
            grant(actor.tenantId(), fileId, userId, Permission.PREVIEW, "APPROVAL", instanceId, actor.userId());
        }
        audit(actor, "FILE_APPROVAL_PERMISSIONS_GRANTED", fileId, requestId);
    }

    @Transactional
    public AccessTicket issueTicket(AuthPrincipal actor, UUID fileId, Permission action, String requestId) {
        return issueTicket(actor, fileId, action, null, requestId);
    }

    @Transactional
    public AccessTicket issueTicket(AuthPrincipal actor, UUID fileId, Permission action, Integer versionNo,
            String requestId) {
        if (action != Permission.PREVIEW && action != Permission.DOWNLOAD) {
            throw badRequest("不支持的文件访问动作");
        }
        lockFile(actor, fileId);
        FileDescriptor descriptor = require(actor, fileId, action);
        int effectiveVersion = versionNo == null ? descriptor.currentVersion() : versionNo;
        if (versionNo != null && versionNo != descriptor.currentVersion()) require(actor, fileId, Permission.VERSION_READ);
        versionStorage(actor.tenantId(), fileId, effectiveVersion);
        if (action == Permission.PREVIEW && !descriptor.previewSupported()) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "该文件不支持在线预览");
        }
        String ticket = UUID.randomUUID() + "." + UUID.randomUUID();
        Instant expiresAt = Instant.now().plus(5, ChronoUnit.MINUTES);
        jdbc.update("""
                INSERT INTO file_access_tickets
                    (ticket_hash, tenant_id, file_id, user_id, action, expires_at, version_no)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, TokenHasher.sha256(ticket), actor.tenantId(), fileId, actor.userId(), action.name(),
                java.sql.Timestamp.from(expiresAt), effectiveVersion);
        audit(actor, "FILE_" + action.name() + "_TICKET_ISSUED", fileId, requestId);
        return new AccessTicket(ticket, action, effectiveVersion, expiresAt);
    }

    public FileContent content(AuthPrincipal actor, UUID fileId, Permission action, String ticket, String requestId) {
        FileDescriptor descriptor = require(actor, fileId, action);
        List<Integer> versions = jdbc.queryForList("""
                SELECT version_no FROM file_access_tickets
                WHERE ticket_hash = ? AND tenant_id = ? AND file_id = ? AND user_id = ? AND action = ?
                  AND expires_at > statement_timestamp()
                """, Integer.class, TokenHasher.sha256(ticket), actor.tenantId(), fileId, actor.userId(),
                action.name());
        if (versions.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "文件访问票据无效或已过期");
        }
        int versionNo = versions.getFirst();
        if (versionNo != descriptor.currentVersion()) require(actor, fileId, Permission.VERSION_READ);
        Stored stored = jdbc.queryForObject("""
                SELECT f.display_name, v.storage_name, v.media_type, v.document_content::text AS document_content
                FROM stored_files f JOIN file_versions v ON v.tenant_id = f.tenant_id AND v.file_id = f.id
                WHERE f.tenant_id = ? AND f.id = ? AND f.status = 'AVAILABLE' AND v.version_no = ?
                """, (rs, row) -> new Stored(rs.getString("display_name"), rs.getString("storage_name"),
                        rs.getString("media_type"), rs.getString("document_content")), actor.tenantId(), fileId,
                versionNo);
        if (stored.documentContent() != null) {
            audit(actor, "FILE_" + action.name(), fileId, requestId);
            String watermark = action == Permission.PREVIEW && descriptor.watermarkEnabled()
                    && policy(actor).watermarkEnabled() ? watermark(actor) : null;
            return new FileContent(stored.displayName(), stored.mediaType(),
                    stored.documentContent().getBytes(java.nio.charset.StandardCharsets.UTF_8), watermark);
        }
        Path path = storageRoot.resolve(actor.tenantId().toString()).resolve(stored.storageName()).normalize();
        try {
            byte[] bytes = Files.readAllBytes(path);
            audit(actor, "FILE_" + action.name(), fileId, requestId);
            String watermark = action == Permission.PREVIEW && descriptor.watermarkEnabled()
                    && policy(actor).watermarkEnabled() ? watermark(actor) : null;
            return new FileContent(stored.displayName(), stored.mediaType(), bytes, watermark);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "文件内容不存在");
        }
    }

    /** Serialize each file's mutations, then evaluate status and grants against the latest committed row. */
    private void lockFile(AuthPrincipal actor, UUID fileId) {
        List<UUID> locked = jdbc.queryForList(
                "SELECT id FROM stored_files WHERE tenant_id = ? AND id = ? FOR UPDATE",
                UUID.class, actor.tenantId(), fileId);
        if (locked.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "文件不存在或无权访问");
    }

    /** Call only after the row lock and every action grant; filenames and MIME are not type authority. */
    private void requireBinaryMutation(AuthPrincipal actor, UUID fileId) {
        String kind = jdbc.queryForObject("SELECT document_kind FROM stored_files WHERE tenant_id = ? AND id = ?",
                String.class, actor.tenantId(), fileId);
        if (!"BINARY".equals(kind)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请在文档中心处理此类文档，不能使用普通文件版本或副本操作");
        }
    }

    private FileDescriptor descriptor(AuthPrincipal actor, UUID fileId) {
        Set<Permission> permissions = EnumSet.noneOf(Permission.class);
        jdbc.queryForList("""
                SELECT DISTINCT p.permission FROM file_permissions p
                JOIN stored_files f ON f.tenant_id = p.tenant_id AND f.id = p.file_id
                WHERE p.tenant_id = ? AND p.file_id = ? AND p.user_id = ? AND f.status = 'AVAILABLE'
                  AND p.revoked_at IS NULL AND (p.expires_at IS NULL OR p.expires_at > statement_timestamp())
                  AND (p.permission <> 'DOWNLOAD' OR NOT f.download_restricted)
                """, String.class, actor.tenantId(), fileId, actor.userId())
                .forEach(value -> permissions.add(Permission.valueOf(value)));
        return jdbc.queryForObject("""
                SELECT id, display_name, media_type, size_bytes, sha256, preview_supported, status,
                       current_version, location_code, owner_user_id, watermark_enabled, retention_until,
                       legal_hold, deleted_at, created_at
                FROM stored_files WHERE tenant_id = ? AND id = ? AND status <> 'PURGED'
                """, (rs, row) -> new FileDescriptor(rs.getObject("id", UUID.class), rs.getString("display_name"),
                        rs.getString("media_type"), rs.getLong("size_bytes"), rs.getString("sha256"),
                        rs.getBoolean("preview_supported"), Set.copyOf(permissions), rs.getString("status"),
                        rs.getInt("current_version"), rs.getString("location_code"),
                        rs.getObject("owner_user_id", UUID.class), rs.getBoolean("watermark_enabled"),
                        instant(rs, "retention_until"), rs.getBoolean("legal_hold"), instant(rs, "deleted_at"),
                        rs.getTimestamp("created_at").toInstant()), actor.tenantId(), fileId);
    }

    private FileDescriptor requireLifecyclePermission(AuthPrincipal actor, UUID fileId, Permission permission,
            String status) {
        Integer allowed = jdbc.queryForObject("""
                SELECT COUNT(*) FROM file_permissions p
                JOIN stored_files f ON f.tenant_id = p.tenant_id AND f.id = p.file_id
                WHERE p.tenant_id = ? AND p.file_id = ? AND p.user_id = ? AND p.permission = ? AND f.status = ?
                  AND p.revoked_at IS NULL AND (p.expires_at IS NULL OR p.expires_at > statement_timestamp())
                """, Integer.class, actor.tenantId(), fileId, actor.userId(), permission.name(), status);
        if (allowed == null || allowed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                "文件不存在或无权访问");
        return descriptor(actor, fileId);
    }

    private void requireActiveUser(UUID tenantId, UUID userId) {
        Integer active = jdbc.queryForObject("SELECT COUNT(*) FROM identity_user_projection WHERE tenant_id = ? AND id = ? "
                + "AND status = 'ACTIVE'", Integer.class, tenantId, userId);
        if (active == null || active == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "租户内成员不存在");
    }

    private StoredUpload storeUpload(AuthPrincipal actor, MultipartFile upload, String displayName) {
        if (upload.isEmpty() || upload.getSize() <= 0) throw badRequest("文件不能为空");
        if (upload.getSize() > MAX_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                "单文件不能超过 10 MB");
        Media media = inspect(displayName, upload.getContentType(), upload);
        String storageName = UUID.randomUUID() + ".bin";
        try {
            String sha256 = fileWriter.write(actor.tenantId(), storageName, upload);
            return new StoredUpload(storageName, sha256, media);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "文件存储失败");
        }
    }

    private VersionStorage versionStorage(UUID tenantId, UUID fileId, int versionNo) {
        List<VersionStorage> versions = jdbc.query("""
                SELECT storage_name, media_type, size_bytes, sha256 FROM file_versions
                WHERE tenant_id = ? AND file_id = ? AND version_no = ?
                """, (rs, row) -> new VersionStorage(rs.getString("storage_name"), rs.getString("media_type"),
                        rs.getLong("size_bytes"), rs.getString("sha256")), tenantId, fileId, versionNo);
        if (versions.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "文件版本不存在");
        return versions.getFirst();
    }

    private void copyStoredFile(UUID tenantId, VersionStorage source, String targetStorageName) {
        try {
            fileWriter.copy(tenantId, source.storageName(), targetStorageName, source.sizeBytes(), source.sha256());
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "文件复制失败，请联系管理员核对来源与存储");
        }
    }

    private void invalidateTickets(UUID tenantId, UUID fileId) {
        jdbc.update("DELETE FROM file_access_tickets WHERE tenant_id = ? AND file_id = ?", tenantId, fileId);
    }

    private void invalidateTickets(UUID tenantId, UUID fileId, UUID userId) {
        jdbc.update("DELETE FROM file_access_tickets WHERE tenant_id = ? AND file_id = ? AND user_id = ?",
                tenantId, fileId, userId);
    }

    private String extension(String name) {
        return name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
    }

    private boolean isPreviewSupported(String mediaType) {
        return Set.of("image/png", "image/jpeg", "image/gif", "image/webp", "application/pdf",
                "audio/mp4", "audio/aac")
                .contains(mediaType);
    }

    private String watermark(AuthPrincipal actor) {
        String tenantName = jdbc.queryForObject("SELECT name FROM identity_tenant_projection WHERE id = ?", String.class,
                actor.tenantId());
        return actor.displayName() + " / " + actor.username() + " / " + tenantName + " / " + Instant.now();
    }

    private Instant instant(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        java.sql.Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private void grant(UUID tenantId, UUID fileId, UUID userId, Permission permission, String sourceType,
            UUID sourceId, UUID grantorId) {
        jdbc.update("""
                INSERT INTO file_permissions (tenant_id, file_id, user_id, permission, source_type, source_id,
                    subject_type, subject_id, granted_by, delegated, source_explanation)
                VALUES (?, ?, ?, ?, ?, ?, 'USER', ?, ?, FALSE, ?)
                ON CONFLICT (file_id,user_id,permission,source_type,source_id) DO UPDATE SET
                    revoked_at=NULL, expires_at=NULL, granted_at=CURRENT_TIMESTAMP, delegated=FALSE,
                    subject_type='USER', subject_id=EXCLUDED.subject_id, granted_by=EXCLUDED.granted_by,
                    source_explanation=EXCLUDED.source_explanation
                """, tenantId, fileId, userId, permission.name(), sourceType, sourceId, userId, grantorId, sourceType);
    }

    private Media inspect(String name, String declaredType, MultipartFile upload) {
        String extension = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        byte[] header = new byte[16];
        int count;
        try (InputStream input = upload.getInputStream()) {
            count = input.read(header);
        } catch (IOException exception) {
            throw badRequest("无法读取文件");
        }
        Media media = switch (extension) {
            case "png" -> new Media("image/png", true, starts(header, count, 0x89, 0x50, 0x4e, 0x47));
            case "jpg", "jpeg" -> new Media("image/jpeg", true, starts(header, count, 0xff, 0xd8, 0xff));
            case "gif" -> new Media("image/gif", true, ascii(header, count, "GIF8"));
            case "webp" -> new Media("image/webp", true,
                    ascii(header, count, "RIFF") && count >= 12 && new String(header, 8, 4).equals("WEBP"));
            case "pdf" -> new Media("application/pdf", true, ascii(header, count, "%PDF-"));
            case "m4a", "mp4" -> new Media("audio/mp4", true,
                    count >= 12 && asciiAt(header, count, 4, "ftyp"));
            case "aac" -> new Media("audio/aac", true,
                    count >= 2 && (header[0] & 0xff) == 0xff && ((header[1] & 0xf6) == 0xf0));
            case "txt" -> new Media("text/plain", false, noNullByte(header, count));
            case "csv" -> new Media("text/csv", false, noNullByte(header, count));
            default -> throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "仅允许 PNG、JPEG、GIF、WebP、PDF、TXT、CSV、M4A 和 AAC 文件");
        };
        if (!media.signatureValid()) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "文件扩展名与内容签名不匹配");
        }
        String normalizedDeclared = declaredType == null ? "" : declaredType.toLowerCase(Locale.ROOT).split(";")[0];
        if (!normalizedDeclared.isBlank() && !"application/octet-stream".equals(normalizedDeclared)
                && !(extension.equals("jpg") && normalizedDeclared.equals("image/jpeg"))
                && !media.type().equals(normalizedDeclared)) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "文件媒体类型与扩展名不匹配");
        }
        return media;
    }

    private String safeDisplayName(String original) {
        String normalized = original == null ? "" : original.replace('\\', '/');
        String value = normalized.substring(normalized.lastIndexOf('/') + 1).trim();
        if (value.isBlank() || value.length() > 255 || value.chars().anyMatch(ch -> ch < 32)) {
            throw badRequest("文件名无效");
        }
        return value;
    }

    private boolean starts(byte[] value, int count, int... expected) {
        if (count < expected.length) return false;
        for (int index = 0; index < expected.length; index++) if ((value[index] & 0xff) != expected[index]) return false;
        return true;
    }

    private boolean ascii(byte[] value, int count, String expected) {
        return count >= expected.length() && new String(value, 0, expected.length()).equals(expected);
    }

    private boolean asciiAt(byte[] value, int count, int offset, String expected) {
        return offset >= 0 && count >= offset + expected.length()
                && new String(value, offset, expected.length()).equals(expected);
    }

    private boolean noNullByte(byte[] value, int count) {
        for (int index = 0; index < Math.max(0, count); index++) if (value[index] == 0) return false;
        return true;
    }

    private void audit(AuthPrincipal actor, String eventType, UUID targetId, String requestId) {
        auditLog.append(actor, eventType, "FILE", targetId, requestId);
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private record Media(String type, boolean previewSupported, boolean signatureValid) { }
    private record Stored(String displayName, String storageName, String mediaType, String documentContent) { }
    private record StoredUpload(String storageName, String sha256, Media media) { }
    private record VersionStorage(String storageName, String mediaType, long sizeBytes, String sha256) { }
    
    
    
    
    
}
