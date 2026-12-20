package com.haochat.file.infrastructure;

import com.haochat.file.DocumentCollaborationService;
import com.haochat.file.SecureFileService;
import com.haochat.file.api.ExternalOfficeAdapter;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.TokenHasher;
import com.haochat.group.GroupService;
import com.haochat.organization.OrganizationService;
import com.haochat.shared.audit.AuditLogPort;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class JdbcDocumentCollaborationService extends DocumentCollaborationService {
    private final JdbcTemplate jdbc; private final SecureFileService files; private final ExternalOfficeAdapter office;
    private final AuditLogPort audit; private final ObjectMapper json; private final GroupService groups; private final OrganizationService organization;
    private final TransactionTemplate batchItemTransaction;
    public JdbcDocumentCollaborationService(JdbcTemplate jdbc,SecureFileService files,ExternalOfficeAdapter office,AuditLogPort audit,ObjectMapper json,GroupService groups,OrganizationService organization,PlatformTransactionManager transactionManager){this.jdbc=jdbc;this.files=files;this.office=office;this.audit=audit;this.json=json;this.groups=groups;this.organization=organization;this.batchItemTransaction=new TransactionTemplate(transactionManager);this.batchItemTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);}

    @Override public List<Document> center(AuthPrincipal actor,CenterView view,UUID scopeId,UUID folderId,String query,int limit,String requestId){
        int safe=Math.max(1,Math.min(limit,200));
        if(view==CenterView.GROUP||view==CenterView.BUSINESS_SPACE){if(scopeId==null)throw bad("DOCUMENT_SCOPE_REQUIRED: 需要范围");requireScope(actor,view==CenterView.GROUP?"GROUP":"BUSINESS_SPACE",scopeId);}
        StringBuilder where=new StringBuilder(" f.tenant_id=? AND f.status<>'PURGED' AND EXISTS(SELECT 1 FROM file_permissions p WHERE p.tenant_id=f.tenant_id AND p.file_id=f.id AND p.user_id=? AND p.permission='VIEW_METADATA' AND p.revoked_at IS NULL AND (p.expires_at IS NULL OR p.expires_at>CURRENT_TIMESTAMP))");
        List<Object> args=new ArrayList<>(List.of(actor.tenantId(),actor.userId()));
        switch(view){case MINE->{where.append(" AND f.status='AVAILABLE' AND f.owner_user_id=?");args.add(actor.userId());}case GROUP->{where.append(" AND f.status='AVAILABLE' AND f.space_type='GROUP' AND f.space_id=?");args.add(scopeId);}case BUSINESS_SPACE->{where.append(" AND f.status='AVAILABLE' AND f.space_type='BUSINESS_SPACE' AND f.space_id=?");args.add(scopeId);}case FAVORITES->{where.append(" AND f.status='AVAILABLE' AND EXISTS(SELECT 1 FROM document_favorites df WHERE df.tenant_id=f.tenant_id AND df.file_id=f.id AND df.user_id=?)");args.add(actor.userId());}case TRASH->where.append(" AND f.status='DELETED'");case SEARCH->{String clean=query==null?"":query.trim().toLowerCase(Locale.ROOT);if(clean.length()<2)throw bad("DOCUMENT_QUERY_INVALID: 搜索至少 2 个字符");where.append(" AND f.status='AVAILABLE' AND LOWER(f.display_name) LIKE ?");args.add("%"+clean+"%");}default->where.append(" AND f.status='AVAILABLE'");}
        if(folderId!=null){where.append(" AND f.folder_id=?");args.add(folderId);}args.add(safe);List<Object> queryArgs=new ArrayList<>();queryArgs.add(actor.userId());queryArgs.addAll(args);
        List<Document> result=jdbc.query("SELECT f.*,EXISTS(SELECT 1 FROM document_favorites df WHERE df.tenant_id=f.tenant_id AND df.file_id=f.id AND df.user_id=?) favorite FROM stored_files f WHERE"+where+" ORDER BY COALESCE(f.deleted_at,f.created_at) DESC,f.id LIMIT ?",(rs,row)->mapDocument(actor,rs),queryArgs.toArray());
        audit.append(actor,"DOCUMENT_CENTER_VIEWED","DOCUMENT_CENTER",view.name(),requestId,Map.of("view",view.name(),"count",result.size()));return result;
    }
    @Override @Transactional public Folder createFolder(AuthPrincipal actor,String spaceType,UUID spaceId,UUID parentId,String name,String requestId){String type=space(spaceType);requireScope(actor,type,spaceId);String clean=cleanName(name,160);if(parentId!=null)requireFolder(actor,parentId,type,spaceId);UUID id=UUID.randomUUID();jdbc.update("INSERT INTO document_folders(id,tenant_id,parent_id,space_type,space_id,name,created_by) VALUES(?,?,?,?,?,?,?)",id,actor.tenantId(),parentId,type,spaceId,clean,actor.userId());audit.append(actor,"DOCUMENT_FOLDER_CREATED","DOCUMENT_FOLDER",id.toString(),requestId,Map.of("spaceType",type));return new Folder(id,parentId,type,spaceId,clean,"ACTIVE");}
    @Override
    public List<Folder> folders(AuthPrincipal actor, String spaceType, UUID spaceId, UUID parentId) {
        String type = space(spaceType);
        requireScope(actor, type, spaceId);
        if (parentId != null) requireFolder(actor, parentId, type, spaceId);
        return jdbc.query("""
                SELECT id, parent_id, space_type, space_id, name, status FROM document_folders
                WHERE tenant_id = ? AND space_type = ? AND space_id IS NOT DISTINCT FROM ?
                  AND parent_id IS NOT DISTINCT FROM ? AND status = 'ACTIVE'
                  AND (space_type <> 'PERSONAL' OR created_by = ?)
                ORDER BY name, id
                """, (rs, row) -> new Folder(rs.getObject("id", UUID.class), rs.getObject("parent_id", UUID.class),
                        rs.getString("space_type"), rs.getObject("space_id", UUID.class), rs.getString("name"),
                        rs.getString("status")), actor.tenantId(), type, spaceId, parentId, actor.userId());
    }
    @Override public List<Template> templates(AuthPrincipal actor){return jdbc.query("SELECT id,name,document_kind,content_json,active FROM document_templates WHERE tenant_id=? AND active=TRUE ORDER BY name",(rs,row)->new Template(rs.getObject("id",UUID.class),rs.getString("name"),Kind.valueOf(rs.getString("document_kind")),map(rs.getString("content_json")),rs.getBoolean("active")),actor.tenantId());}
    @Override @Transactional public Template createTemplate(AuthPrincipal actor,String name,Kind kind,Map<String,Object> supplied,String requestId){if(!actor.isTenantAdmin())throw new ResponseStatusException(HttpStatus.FORBIDDEN,"DOCUMENT_TEMPLATE_ADMIN_REQUIRED: 需要企业管理员权限");if(kind!=Kind.HAOCHAT_RICH_TEXT&&kind!=Kind.HAOCHAT_TABLE)throw bad("DOCUMENT_TEMPLATE_KIND_INVALID: 模板仅支持原生富文本和基础表格");String clean=cleanName(name,160);Map<String,Object> content=safeContent(kind,supplied);UUID id=UUID.randomUUID();jdbc.update("INSERT INTO document_templates(id,tenant_id,name,document_kind,content_json,created_by) VALUES(?,?,?,?,?::jsonb,?)",id,actor.tenantId(),clean,kind.name(),json(content),actor.userId());audit.append(actor,"DOCUMENT_TEMPLATE_CREATED","DOCUMENT_TEMPLATE",id.toString(),requestId,Map.of("kind",kind.name()));return new Template(id,clean,kind,content,true);}
    @Override
    @Transactional
    public Document create(AuthPrincipal actor, String name, Kind kind, Map<String, Object> supplied, UUID templateId,
            String spaceType, UUID spaceId, UUID folderId, String sensitivity, String key, String requestId) {
        requireKey(key);
        CommandResult duplicate = command(actor, key, "CREATE", null);
        if (duplicate != null) return document(actor, duplicate.fileId());
        if (kind == Kind.EXTERNAL_OFFICE && !office.available()) {
            throw unavailable("DOCUMENT_OFFICE_UNAVAILABLE: " + office.unavailableReason());
        }
        String type = space(spaceType);
        requireScope(actor, type, spaceId);
        if (folderId != null) requireFolder(actor, folderId, type, spaceId);
        Map<String, Object> content = templateId == null ? safeContent(kind, supplied) : template(actor, templateId, kind);
        UUID fileId = UUID.randomUUID();
        String display = cleanName(name, 255);
        String data = json(content);
        byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        String hash = sha256(bytes);
        String media = kind == Kind.HAOCHAT_TABLE ? "application/vnd.haochat.table+json" : "application/vnd.haochat.richtext+json";
        jdbc.update("""
                INSERT INTO stored_files(id,tenant_id,owner_user_id,display_name,storage_name,media_type,size_bytes,
                    sha256,preview_supported,current_version,location_code,document_kind,folder_id,space_type,space_id,
                    sensitivity,ownership_type,responsible_user_id)
                VALUES(?,?,?,?,?,?,?,?,TRUE,1,?,?,?,?,?,?,?,?)
                """, fileId, actor.tenantId(), actor.userId(), display, fileId + ".native", media, bytes.length, hash,
                "PERSONAL", kind.name(), folderId, type, spaceId, sensitivity(sensitivity), "ORGANIZATION", actor.userId());
        jdbc.update("""
                INSERT INTO file_versions(tenant_id,file_id,version_no,storage_name,media_type,size_bytes,sha256,
                    created_by,document_content,save_source) VALUES(?,?,1,?,?,?,?,?,?::jsonb,'TEMPLATE')
                """, actor.tenantId(), fileId, nativeVersionName(fileId, 1), media, bytes.length, hash, actor.userId(), data);
        for (Permission permission : Permission.values()) grantOwner(actor, fileId, permission);
        recordResult(actor, key, fileId, 1, "CREATE");
        audit(actor, "DOCUMENT_CREATED", fileId, requestId, Map.of("kind", kind.name(), "spaceType", type));
        return document(actor, fileId);
    }
    @Override
    public Content content(AuthPrincipal actor, UUID fileId, Integer version, String requestId) {
        files.require(actor, fileId, Permission.PREVIEW);
        if (version != null) files.require(actor, fileId, Permission.VERSION_READ);
        Document document = document(actor, fileId);
        return readVersion(actor, document, version == null ? document.currentVersion() : version, requestId);
    }

    private Content readVersion(AuthPrincipal actor, Document document, int version, String requestId) {
        if (document.kind() != Kind.HAOCHAT_RICH_TEXT && document.kind() != Kind.HAOCHAT_TABLE) {
            throw conflict("DOCUMENT_NATIVE_FORMAT: 请使用该文件格式对应的预览或版本入口");
        }
        UUID fileId = document.id();
        Content result = jdbc.query("""
                SELECT document_content, sha256, created_at FROM file_versions
                WHERE tenant_id=? AND file_id=? AND version_no=?
                """, (rs, row) -> {
            String data = rs.getString("document_content");
            return new Content(fileId, version, document.kind(), storedNativeContent(document.kind(), data),
                    etag(fileId, version, rs.getString("sha256")),
                    rs.getTimestamp("created_at").toInstant());
        }, actor.tenantId(), fileId, version).stream().findFirst()
                .orElseThrow(() -> notFound("DOCUMENT_VERSION_NOT_FOUND: 版本不存在"));
        audit(actor, "DOCUMENT_CONTENT_VIEWED", fileId, requestId, Map.of("version", version));
        return result;
    }
    @Override
    @Transactional
    public Draft saveDraft(AuthPrincipal actor, UUID fileId, int baseVersion, Map<String, Object> supplied,
            String key, String requestId) {
        return saveDraft(actor, fileId, baseVersion, supplied, key, null, requestId);
    }

    @Override
    @Transactional
    public Draft saveDraft(AuthPrincipal actor, UUID fileId, int baseVersion, Map<String, Object> supplied,
            String key, String expectedDraftKey, String requestId) {
        files.require(actor, fileId, Permission.EDIT_CONTENT);
        requireKey(key);
        lockDraftKey(actor, key);
        Document current = lockedDocument(actor, fileId, baseVersion, Permission.EDIT_CONTENT);
        Map<String, Object> content = safeContent(current.kind(), supplied);
        String data = json(content);
        UUID previous = jdbc.query("""
                SELECT file_id FROM document_drafts
                WHERE tenant_id=? AND user_id=? AND idempotency_key=?
                """, (rs, row) -> rs.getObject(1, UUID.class), actor.tenantId(), actor.userId(), key)
                .stream().findFirst().orElse(null);
        if (previous != null) {
            if (!fileId.equals(previous)) throw keyConflict();
            Draft replay = draft(actor, fileId);
            if (replay.baseVersion() != baseVersion || !replay.content().equals(content)) throw keyConflict();
            return replay;
        }
        verifyDraft(actor, fileId, expectedDraftKey);
        jdbc.update("""
                INSERT INTO document_drafts(tenant_id, file_id, user_id, base_version, content_json, idempotency_key)
                VALUES(?, ?, ?, ?, ?::jsonb, ?)
                ON CONFLICT(file_id, user_id) DO UPDATE SET base_version=EXCLUDED.base_version,
                    content_json=EXCLUDED.content_json, idempotency_key=EXCLUDED.idempotency_key,
                    updated_at=CURRENT_TIMESTAMP
                """, actor.tenantId(), fileId, actor.userId(), baseVersion, data, key);
        audit(actor, "DOCUMENT_DRAFT_SAVED", fileId, requestId, Map.of("baseVersion", baseVersion));
        return new Draft(fileId, baseVersion, content, key, Instant.now());
    }
    @Override public Draft draft(AuthPrincipal actor,UUID fileId){files.require(actor,fileId,Permission.EDIT_CONTENT);return jdbc.query("SELECT base_version,content_json,idempotency_key,updated_at FROM document_drafts WHERE tenant_id=? AND file_id=? AND user_id=?",(rs,row)->new Draft(fileId,rs.getInt("base_version"),map(rs.getString("content_json")),rs.getString("idempotency_key"),rs.getTimestamp("updated_at").toInstant()),actor.tenantId(),fileId,actor.userId()).stream().findFirst().orElseThrow(()->notFound("DOCUMENT_DRAFT_NOT_FOUND: 草稿不存在"));}
    @Override
    @Transactional
    public Content save(AuthPrincipal actor, UUID fileId, int baseVersion, Map<String, Object> supplied,
            String source, String key, String requestId) {
        return save(actor, fileId, baseVersion, supplied, source, key, null, requestId);
    }

    @Override
    @Transactional
    public Content save(AuthPrincipal actor, UUID fileId, int baseVersion, Map<String, Object> supplied,
            String source, String key, String expectedDraftKey, String requestId) {
        files.require(actor, fileId, Permission.EDIT_CONTENT);
        files.require(actor, fileId, Permission.CREATE_VERSION);
        requireKey(key);
        CommandResult replay = command(actor, key, "SAVE", fileId);
        if (replay != null) {
            files.require(actor, fileId, Permission.PREVIEW);
            Document current = lockedDocument(actor, fileId, null, Permission.EDIT_CONTENT, Permission.CREATE_VERSION,
                    Permission.PREVIEW);
            if (replay.versionNo() != current.currentVersion()) files.require(actor, fileId, Permission.VERSION_READ);
            return readVersion(actor, current, replay.versionNo(), requestId);
        }
        Document current = lockedDocument(actor, fileId, baseVersion, Permission.EDIT_CONTENT, Permission.CREATE_VERSION);
        verifyDraft(actor, fileId, expectedDraftKey);
        Map<String, Object> content = safeContent(current.kind(), supplied);
        String data = json(content);
        byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        int next = current.currentVersion() + 1;
        String saveSource = Set.of("AUTO_SAVE", "MANUAL_SAVE").contains(source) ? source : "MANUAL_SAVE";
        String hash = sha256(bytes);
        insertNativeVersion(actor, fileId, next, baseVersion, saveSource, data, bytes.length, hash);
        jdbc.update("DELETE FROM document_drafts WHERE tenant_id=? AND file_id=? AND user_id=?",
                actor.tenantId(), fileId, actor.userId());
        recordResult(actor, key, fileId, next, "SAVE");
        audit(actor, "DOCUMENT_VERSION_CREATED", fileId, requestId, Map.of("version", next, "source", saveSource));
        return new Content(fileId, next, current.kind(), content, etag(fileId, next, hash), Instant.now());
    }

    private void lockDraftKey(AuthPrincipal actor, String key) {
        String scope = "draft:" + actor.tenantId() + ":" + actor.userId() + ":" + key;
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", (rs, row) -> 0, scope);
    }

    /** Called with the document row locked. Missing field means a legacy, unconditioned writer. */
    private void verifyDraft(AuthPrincipal actor, UUID fileId, String expectedDraftKey) {
        if (expectedDraftKey == null) return;
        String current = jdbc.query("""
                SELECT idempotency_key FROM document_drafts WHERE tenant_id=? AND file_id=? AND user_id=?
                """, (rs, row) -> rs.getString(1), actor.tenantId(), fileId, actor.userId())
                .stream().findFirst().orElse("");
        if (!expectedDraftKey.equals(current)) {
            throw conflict("DOCUMENT_DRAFT_CONFLICT: 本人云草稿已变化，请先核对");
        }
    }

    private Document lockedDocument(AuthPrincipal actor, UUID fileId, Integer expectedVersion, Permission... required) {
        Integer latest = jdbc.query("SELECT current_version FROM stored_files WHERE tenant_id=? AND id=? FOR UPDATE",
                (rs, row) -> rs.getInt(1), actor.tenantId(), fileId).stream().findFirst()
                .orElseThrow(() -> notFound("DOCUMENT_NOT_FOUND: 文档不存在"));
        for (Permission permission : required) files.require(actor, fileId, permission);
        Document current = document(actor, fileId);
        if (expectedVersion != null && !expectedVersion.equals(latest)) {
            throw conflict("DOCUMENT_VERSION_CONFLICT: 当前版本为 " + latest);
        }
        return current;
    }

    private void recordResult(AuthPrincipal actor, String key, UUID fileId, int version, String type) {
        jdbc.update("""
                INSERT INTO document_command_results
                    (tenant_id, actor_user_id, idempotency_key, file_id, version_no, command_type)
                VALUES (?, ?, ?, ?, ?, ?)
                """, actor.tenantId(), actor.userId(), key, fileId, version, type);
    }
    @Override public List<Version> versions(AuthPrincipal actor,UUID fileId){files.require(actor,fileId,Permission.VERSION_READ);return jdbc.query("SELECT version_no,COALESCE(base_version,0) base_version,save_source,size_bytes,sha256,created_by,created_at FROM file_versions WHERE tenant_id=? AND file_id=? ORDER BY version_no DESC",(rs,row)->new Version(rs.getInt("version_no"),rs.getInt("base_version"),rs.getString("save_source"),rs.getLong("size_bytes"),rs.getString("sha256"),rs.getObject("created_by",UUID.class),rs.getTimestamp("created_at").toInstant()),actor.tenantId(),fileId);}
    @Override
    @Transactional
    public Content restoreVersion(AuthPrincipal actor, UUID fileId, int sourceVersion, String key, String requestId) {
        return restoreVersion(actor, fileId, sourceVersion, null, key, requestId);
    }

    @Override
    @Transactional
    public Content restoreVersion(AuthPrincipal actor, UUID fileId, int sourceVersion, Integer expectedVersion,
            String key, String requestId) {
        files.require(actor, fileId, Permission.VERSION_RESTORE);
        files.require(actor, fileId, Permission.CREATE_VERSION);
        files.require(actor, fileId, Permission.VERSION_READ);
        requireKey(key);
        CommandResult replay = command(actor, key, "RESTORE", fileId);
        if (replay != null) {
            if (!Objects.equals(replay.baseVersion(), sourceVersion)) throw keyConflict();
            return content(actor, fileId, replay.versionNo(), requestId);
        }
        Document current = lockedDocument(actor, fileId, expectedVersion, Permission.VERSION_RESTORE,
                Permission.CREATE_VERSION, Permission.VERSION_READ);
        Content source = content(actor, fileId, sourceVersion, requestId);
        String data = json(source.content());
        byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        int next = current.currentVersion() + 1;
        String hash = sha256(bytes);
        insertNativeVersion(actor, fileId, next, sourceVersion, "RESTORE", data, bytes.length, hash);
        recordResult(actor, key, fileId, next, "RESTORE");
        audit(actor, "DOCUMENT_VERSION_RESTORED", fileId, requestId,
                Map.of("sourceVersion", sourceVersion, "version", next));
        return new Content(fileId, next, current.kind(), source.content(), etag(fileId, next, hash), Instant.now());
    }
    @Override @Transactional public Document favorite(AuthPrincipal actor,UUID fileId,boolean favorite,String requestId){files.require(actor,fileId,Permission.VIEW_METADATA);if(favorite)jdbc.update("INSERT INTO document_favorites(tenant_id,file_id,user_id) VALUES(?,?,?) ON CONFLICT DO NOTHING",actor.tenantId(),fileId,actor.userId());else jdbc.update("DELETE FROM document_favorites WHERE tenant_id=? AND file_id=? AND user_id=?",actor.tenantId(),fileId,actor.userId());audit(actor,favorite?"DOCUMENT_FAVORITED":"DOCUMENT_UNFAVORITED",fileId,requestId,Map.of());return document(actor,fileId);}
    @Override
    @Transactional
    public Grant grant(AuthPrincipal actor, UUID fileId, SubjectType type, UUID subjectId,
            Set<Permission> permissions, Instant expiresAt, boolean delegated, String requestId) {
        lockPermissionFile(actor, fileId);
        var own = files.require(actor, fileId, Permission.MANAGE_PERMISSIONS);
        if (permissions.isEmpty()) throw bad("DOCUMENT_GRANT_EMPTY: 权限不能为空");
        if (expiresAt != null && !expiresAt.isAfter(Instant.now())) {
            throw bad("DOCUMENT_GRANT_EXPIRY_INVALID: 授权有效期必须晚于当前时间");
        }
        if (!own.permissions().containsAll(permissions)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "DOCUMENT_GRANT_EXCEEDS_ACTOR: 不能授予超过自身的权限");
        }
        FileGrantAuthority.require(jdbc, actor, fileId, permissions, expiresAt, delegated);
        List<UUID> users = subjectUsers(actor, type, subjectId);
        java.sql.Timestamp expiry = expiresAt == null ? null : java.sql.Timestamp.from(expiresAt);
        for (UUID userId : users) {
            for (Permission permission : permissions) {
                jdbc.update("""
                        INSERT INTO file_permissions(tenant_id,file_id,user_id,permission,source_type,source_id,
                            subject_type,subject_id,expires_at,granted_by,delegated,source_explanation)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                        ON CONFLICT(file_id,user_id,permission,source_type,source_id) DO UPDATE SET
                            revoked_at=NULL, expires_at=EXCLUDED.expires_at, granted_at=CURRENT_TIMESTAMP,
                            granted_by=EXCLUDED.granted_by, delegated=EXCLUDED.delegated,
                            source_explanation=EXCLUDED.source_explanation
                        """, actor.tenantId(), fileId, userId, permission.name(), source(type), subjectId,
                        type.name(), subjectId, expiry, actor.userId(), delegated, type.name() + ":" + subjectId);
            }
            jdbc.update("DELETE FROM file_access_tickets WHERE tenant_id=? AND file_id=? AND user_id=?",
                    actor.tenantId(), fileId, userId);
        }
        audit(actor, "DOCUMENT_PERMISSION_GRANTED", fileId, requestId,
                Map.of("subjectType", type.name(), "permissionCount", permissions.size(), "resolvedUsers", users.size()));
        return new Grant(fileId, type, subjectId, Set.copyOf(permissions), expiresAt, delegated,
                type.name() + ":" + subjectId, null);
    }

    @Override
    @Transactional
    public Grant revoke(AuthPrincipal actor, UUID fileId, SubjectType type, UUID subjectId,
            Set<Permission> permissions, String requestId) {
        lockPermissionFile(actor, fileId);
        files.require(actor, fileId, Permission.MANAGE_PERMISSIONS);
        for (Permission permission : permissions) {
            jdbc.update("""
                    DELETE FROM file_access_tickets t WHERE t.tenant_id=? AND t.file_id=? AND EXISTS (
                        SELECT 1 FROM file_permissions p WHERE p.tenant_id=t.tenant_id AND p.file_id=t.file_id
                          AND p.user_id=t.user_id AND p.subject_type=? AND p.subject_id=? AND p.permission=?)
                    """, actor.tenantId(), fileId, type.name(), subjectId, permission.name());
            jdbc.update("""
                    UPDATE file_permissions SET revoked_at=CURRENT_TIMESTAMP
                    WHERE tenant_id=? AND file_id=? AND subject_type=? AND subject_id=? AND permission=?
                    """, actor.tenantId(), fileId, type.name(), subjectId, permission.name());
        }
        audit(actor, "DOCUMENT_PERMISSION_REVOKED", fileId, requestId,
                Map.of("subjectType", type.name(), "permissionCount", permissions.size()));
        return new Grant(fileId, type, subjectId, Set.copyOf(permissions), null, false,
                type.name() + ":" + subjectId, Instant.now());
    }

    private void lockPermissionFile(AuthPrincipal actor, UUID fileId) {
        List<UUID> locked = jdbc.queryForList(
                "SELECT id FROM stored_files WHERE tenant_id=? AND id=? FOR UPDATE",
                UUID.class, actor.tenantId(), fileId);
        if (locked.isEmpty()) throw notFound("DOCUMENT_NOT_FOUND: 文档不存在");
    }
    @Override
    public List<PermissionExplanation> explain(AuthPrincipal actor, UUID fileId) {
        files.require(actor, fileId, Permission.VIEW_METADATA);
        boolean downloadRestricted = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT download_restricted FROM stored_files WHERE tenant_id=? AND id=?",
                Boolean.class, actor.tenantId(), fileId));
        return Arrays.stream(Permission.values()).map(permission -> {
            if (permission == Permission.DOWNLOAD && downloadRestricted) {
                return new PermissionExplanation(permission, false, "FILE_POLICY", "文件策略禁止下载，已有授权不能绕过", null);
            }
            var rows = jdbc.queryForList("""
                    SELECT source_type,source_explanation,expires_at FROM file_permissions
                    WHERE tenant_id=? AND file_id=? AND user_id=? AND permission=? AND revoked_at IS NULL
                      AND (expires_at IS NULL OR expires_at>statement_timestamp()) ORDER BY granted_at DESC
                    """, actor.tenantId(), fileId, actor.userId(), permission.name());
            if (rows.isEmpty()) return new PermissionExplanation(permission, false, "DEFAULT_DENY", "未找到有效授权", null);
            var row = rows.getFirst();
            return new PermissionExplanation(permission, true, String.valueOf(row.get("source_type")),
                    String.valueOf(row.get("source_explanation")),
                    row.get("expires_at") instanceof java.sql.Timestamp timestamp ? timestamp.toInstant() : null);
        }).toList();
    }
    @Override @Transactional public BatchResult batch(AuthPrincipal actor,String operation,List<UUID> fileIds,UUID targetId,BatchGrant grant,String confirmation,String requestId){String op=operation.trim().toUpperCase(Locale.ROOT);if(!Set.of("SOFT_DELETE","RESTORE","MOVE","DOWNLOAD","GRANT").contains(op))throw bad("DOCUMENT_BATCH_OPERATION_INVALID: 批量操作无效");TargetFolder target=null;if("MOVE".equals(op)){if(targetId==null)throw bad("DOCUMENT_TARGET_REQUIRED: 缺少目标文件夹");target=targetFolder(actor,targetId);}if("GRANT".equals(op)&&grant==null)throw bad("DOCUMENT_GRANT_REQUIRED: 缺少批量授权参数");UUID batchId=UUID.randomUUID();jdbc.update("INSERT INTO document_batch_operations(id,tenant_id,actor_user_id,operation,request_id) VALUES(?,?,?,?,?)",batchId,actor.tenantId(),actor.userId(),op,requestId);List<BatchItem> items=new ArrayList<>();TargetFolder finalTarget=target;for(UUID fileId:new LinkedHashSet<>(fileIds)){try{Object result=batchItemTransaction.execute(status->applyBatchItem(actor,op,fileId,finalTarget,grant,confirmation,requestId));items.add(new BatchItem(fileId,true,null,"成功",result));}catch(ResponseStatusException failure){items.add(new BatchItem(fileId,false,errorCode(failure),failure.getReason(),null));}jdbc.update("INSERT INTO document_batch_results(batch_id,file_id,success,error_code,message) VALUES(?,?,?,?,?)",batchId,fileId,items.getLast().success(),items.getLast().errorCode(),items.getLast().message());}audit.append(actor,"DOCUMENT_BATCH_EXECUTED","DOCUMENT_BATCH",batchId.toString(),requestId,Map.of("operation",op,"count",items.size(),"successCount",items.stream().filter(BatchItem::success).count()));return new BatchResult(batchId,op,List.copyOf(items));}
    @Override
    @Transactional
    public Document classify(AuthPrincipal actor, UUID fileId, String sensitivity, boolean downloadRestricted,
            boolean openWithRestricted, boolean watermarkEnabled, String requestId) {
        lockPermissionFile(actor, fileId);
        files.require(actor, fileId, Permission.MANAGE_PERMISSIONS);
        jdbc.update("""
                UPDATE stored_files SET sensitivity=?,download_restricted=?,open_with_restricted=?,watermark_enabled=?
                WHERE tenant_id=? AND id=?
                """, sensitivity(sensitivity), downloadRestricted, openWithRestricted, watermarkEnabled, actor.tenantId(), fileId);
        jdbc.update("DELETE FROM file_access_tickets WHERE tenant_id=? AND file_id=?", actor.tenantId(), fileId);
        audit(actor, "DOCUMENT_CLASSIFICATION_CHANGED", fileId, requestId, Map.of("sensitivity", sensitivity,
                "downloadRestricted", downloadRestricted, "openWithRestricted", openWithRestricted));
        return document(actor, fileId);
    }
    @Override
    @Transactional
    public OpenWithTicket openWith(AuthPrincipal actor, UUID fileId, String requestId) {
        lockPermissionFile(actor, fileId);
        Document document = document(actor, fileId);
        if (document.openWithRestricted() || document.downloadRestricted()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "DOCUMENT_OPEN_WITH_RESTRICTED: 企业策略禁止使用外部应用");
        }
        var descriptor = files.require(actor, fileId, Permission.DOWNLOAD);
        var ticket = files.issueTicket(actor, fileId, Permission.DOWNLOAD, requestId);
        audit(actor, "DOCUMENT_OPEN_WITH_TICKET_ISSUED", fileId, requestId, Map.of("version", ticket.versionNo()));
        return new OpenWithTicket(ticket.ticket(), ticket.versionNo(), ticket.expiresAt(), descriptor.mediaType(),
                descriptor.displayName());
    }
    @Override
    @Transactional
    public Document transferOwnership(AuthPrincipal actor, UUID fileId, UUID newOwner, String confirmation,
            String requestId) {
        lockPermissionFile(actor, fileId);
        var descriptor = files.require(actor, fileId, Permission.OWNERSHIP_TRANSFER);
        files.require(actor, fileId, Permission.MANAGE_PERMISSIONS);
        if (!"TRANSFER_OWNERSHIP".equals(confirmation)) {
            throw bad("DOCUMENT_OWNERSHIP_CONFIRMATION_REQUIRED: 需要确认所有权转移");
        }
        if (organization.directory(actor, null, null).stream().noneMatch(member -> member.id().equals(newOwner))) {
            throw notFound("DOCUMENT_OWNER_NOT_FOUND: 新责任人不存在");
        }
        if (descriptor.ownerUserId().equals(newOwner)) return document(actor, fileId);
        jdbc.update("UPDATE stored_files SET owner_user_id=?,responsible_user_id=? WHERE tenant_id=? AND id=?",
                newOwner, newOwner, actor.tenantId(), fileId);
        jdbc.update("""
                UPDATE file_permissions SET revoked_at=CURRENT_TIMESTAMP
                WHERE tenant_id=? AND file_id=? AND user_id=? AND source_type='OWNER' AND revoked_at IS NULL
                """, actor.tenantId(), fileId, descriptor.ownerUserId());
        for (Permission permission : Permission.values()) grantOwner(actor.tenantId(), fileId, newOwner, permission);
        jdbc.update("DELETE FROM file_access_tickets WHERE tenant_id=? AND file_id=?", actor.tenantId(), fileId);
        audit(actor, "DOCUMENT_OWNERSHIP_TRANSFERRED", fileId, requestId, Map.of("newOwnerUserId", newOwner.toString()));
        return document(new AuthPrincipal(actor.tenantId(), newOwner, "transferred-owner", "新责任人", "MEMBER"), fileId);
    }
    @Override @Transactional public PurgePreview purgePreview(AuthPrincipal actor,UUID fileId,String requestId){var file=deletedFileForPurge(actor,fileId);if(file.legalHold()||file.retentionUntil()!=null&&file.retentionUntil().isAfter(Instant.now()))throw conflict("DOCUMENT_PURGE_BLOCKED: 文档处于法务保全或留存期");String token=UUID.randomUUID()+"."+UUID.randomUUID();Instant expires=Instant.now().plus(5,ChronoUnit.MINUTES);int count=jdbc.queryForObject("SELECT COUNT(*) FROM file_versions WHERE tenant_id=? AND file_id=?",Integer.class,actor.tenantId(),fileId);jdbc.update("INSERT INTO document_purge_confirmations(token_hash,tenant_id,file_id,actor_user_id,expected_version,expires_at) VALUES(?,?,?,?,?,?)",TokenHasher.sha256(token),actor.tenantId(),fileId,actor.userId(),file.currentVersion(),java.sql.Timestamp.from(expires));audit(actor,"DOCUMENT_PURGE_PREVIEWED",fileId,requestId,Map.of("versionCount",count));return new PurgePreview(fileId,file.currentVersion(),file.legalHold(),file.retentionUntil(),count,token,expires);}
    @Override @Transactional public void purge(AuthPrincipal actor,UUID fileId,String token,String confirmation,String requestId){if(!"PURGE_DOCUMENT".equals(confirmation))throw bad("DOCUMENT_PURGE_CONFIRMATION_REQUIRED: 需要二步确认");Integer valid=jdbc.queryForObject("SELECT COUNT(*) FROM document_purge_confirmations WHERE token_hash=? AND tenant_id=? AND file_id=? AND actor_user_id=? AND consumed_at IS NULL AND expires_at>CURRENT_TIMESTAMP AND expected_version=(SELECT current_version FROM stored_files WHERE tenant_id=? AND id=?)",Integer.class,TokenHasher.sha256(token),actor.tenantId(),fileId,actor.userId(),actor.tenantId(),fileId);if(valid==null||valid==0)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"DOCUMENT_PURGE_TOKEN_INVALID: 预检令牌无效或已过期");files.purge(actor,fileId,"PURGE",requestId);jdbc.update("UPDATE document_purge_confirmations SET consumed_at=CURRENT_TIMESTAMP WHERE token_hash=?",TokenHasher.sha256(token));}
    @Override @Transactional public ExternalShareAuthorization authorizeExternalShare(AuthPrincipal actor,UUID fileId,String approvalReference,String recipientHint,Instant expiresAt,String requestId){files.require(actor,fileId,Permission.EXTERNAL_SHARE);Boolean enabled=jdbc.queryForObject("SELECT COALESCE((SELECT external_sharing_enabled FROM tenant_file_policies WHERE tenant_id=?),FALSE)",Boolean.class,actor.tenantId());if(!Boolean.TRUE.equals(enabled))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"DOCUMENT_EXTERNAL_SHARE_DISABLED: 企业未启用外部分享");if(expiresAt==null||!expiresAt.isAfter(Instant.now())||expiresAt.isAfter(Instant.now().plus(7,ChronoUnit.DAYS)))throw bad("DOCUMENT_EXTERNAL_SHARE_EXPIRY_INVALID: 有效期必须在 7 天内");String approval=cleanName(approvalReference,160);String recipient=cleanName(recipientHint,160);UUID id=UUID.randomUUID();jdbc.update("INSERT INTO document_external_share_authorizations(id,tenant_id,file_id,created_by,approval_reference,recipient_hint,expires_at) VALUES(?,?,?,?,?,?,?)",id,actor.tenantId(),fileId,actor.userId(),approval,recipient,java.sql.Timestamp.from(expiresAt));audit(actor,"DOCUMENT_EXTERNAL_SHARE_AUTHORIZED",fileId,requestId,Map.of("shareId",id.toString(),"approvalReference",approval));return new ExternalShareAuthorization(id,fileId,approval,recipient,"AUTHORIZED",expiresAt,"NOT_DELIVERED");}
    @Override @Transactional public ExternalShareAuthorization revokeExternalShare(AuthPrincipal actor,UUID fileId,UUID shareId,String confirmation,String requestId){files.require(actor,fileId,Permission.EXTERNAL_SHARE);if(!"REVOKE_EXTERNAL_SHARE".equals(confirmation))throw bad("DOCUMENT_EXTERNAL_SHARE_CONFIRMATION_REQUIRED: 需要确认撤销");var rows=jdbc.query("SELECT approval_reference,recipient_hint,expires_at FROM document_external_share_authorizations WHERE id=? AND tenant_id=? AND file_id=? AND status='AUTHORIZED'",(rs,row)->new ExternalShareAuthorization(shareId,fileId,rs.getString("approval_reference"),rs.getString("recipient_hint"),"REVOKED",rs.getTimestamp("expires_at").toInstant(),"NOT_DELIVERED"),shareId,actor.tenantId(),fileId);if(rows.isEmpty())throw notFound("DOCUMENT_EXTERNAL_SHARE_NOT_FOUND: 外部分享授权不存在");jdbc.update("UPDATE document_external_share_authorizations SET status='REVOKED',revoked_at=CURRENT_TIMESTAMP WHERE id=?",shareId);audit(actor,"DOCUMENT_EXTERNAL_SHARE_REVOKED",fileId,requestId,Map.of("shareId",shareId.toString()));return rows.getFirst();}
    @Override public ExternalOfficeAdapter.OfficeSession officeSession(AuthPrincipal actor,UUID fileId,String requestId){var descriptor=files.require(actor,fileId,Permission.EDIT_CONTENT);Document d=document(actor,fileId);if(d.kind()!=Kind.EXTERNAL_OFFICE)throw bad("DOCUMENT_NATIVE_FORMAT: 原生文档不需要外部 Office");Boolean enabled=jdbc.queryForObject("SELECT external_office_enabled FROM tenant_file_policies WHERE tenant_id=?",Boolean.class,actor.tenantId());if(!Boolean.TRUE.equals(enabled))throw unavailable("DOCUMENT_OFFICE_DISABLED: 企业未启用外部 Office");return office.createSession(actor,fileId,d.currentVersion(),descriptor.permissions(),"office-callback:"+UUID.randomUUID(),requestId);}

    private Object applyBatchItem(AuthPrincipal actor,String operation,UUID fileId,TargetFolder target,BatchGrant batchGrant,String confirmation,String requestId){return switch(operation){case "SOFT_DELETE"->{files.softDelete(actor,fileId,confirmation,requestId);yield null;}case "RESTORE"->files.restore(actor,fileId,requestId);case "MOVE"->{files.require(actor,fileId,Permission.MOVE);try{int updated=jdbc.update("UPDATE stored_files SET folder_id=?,space_type=?,space_id=? WHERE tenant_id=? AND id=?",target.id(),target.spaceType(),target.spaceId(),actor.tenantId(),fileId);if(updated!=1)throw notFound("DOCUMENT_NOT_FOUND: 文档不存在");}catch(DataIntegrityViolationException failure){throw bad("DOCUMENT_MOVE_TARGET_INVALID: 目标文件夹已失效");}audit(actor,"DOCUMENT_MOVED",fileId,requestId,Map.of("targetFolderId",target.id().toString(),"spaceType",target.spaceType()));yield document(actor,fileId);}case "DOWNLOAD"->{Document d=document(actor,fileId);if(d.downloadRestricted())throw new ResponseStatusException(HttpStatus.FORBIDDEN,"DOCUMENT_DOWNLOAD_RESTRICTED: 企业策略禁止下载");var ticket=files.issueTicket(actor,fileId,Permission.DOWNLOAD,requestId);yield new DownloadAccess(ticket.ticket(),ticket.versionNo(),ticket.expiresAt());}case "GRANT"->grant(actor,fileId,batchGrant.subjectType(),batchGrant.subjectId(),batchGrant.permissions(),batchGrant.expiresAt(),batchGrant.delegated(),requestId);default->throw bad("DOCUMENT_BATCH_OPERATION_INVALID: 批量操作无效");};}

    private Document document(AuthPrincipal actor,UUID id){var descriptor=files.require(actor,id,Permission.VIEW_METADATA);return jdbc.query("SELECT f.*,EXISTS(SELECT 1 FROM document_favorites d WHERE d.tenant_id=f.tenant_id AND d.file_id=f.id AND d.user_id=?) favorite FROM stored_files f WHERE f.tenant_id=? AND f.id=?",(rs,row)->new Document(id,rs.getString("display_name"),Kind.valueOf(rs.getString("document_kind")),rs.getString("status"),rs.getInt("current_version"),etag(id,rs.getInt("current_version"),rs.getString("sha256")),rs.getString("space_type"),rs.getObject("space_id",UUID.class),rs.getObject("folder_id",UUID.class),rs.getString("sensitivity"),rs.getBoolean("download_restricted"),rs.getBoolean("open_with_restricted"),rs.getBoolean("favorite"),descriptor.permissions(),rs.getTimestamp("created_at").toInstant()),actor.userId(),actor.tenantId(),id).stream().findFirst().orElseThrow(()->notFound("DOCUMENT_NOT_FOUND: 文档不存在"));}
    private Document mapDocument(AuthPrincipal actor,java.sql.ResultSet rs)throws java.sql.SQLException{UUID id=rs.getObject("id",UUID.class);return new Document(id,rs.getString("display_name"),Kind.valueOf(rs.getString("document_kind")),rs.getString("status"),rs.getInt("current_version"),etag(id,rs.getInt("current_version"),rs.getString("sha256")),rs.getString("space_type"),rs.getObject("space_id",UUID.class),rs.getObject("folder_id",UUID.class),rs.getString("sensitivity"),rs.getBoolean("download_restricted"),rs.getBoolean("open_with_restricted"),rs.getBoolean("favorite"),activePermissions(actor,id),Optional.ofNullable(rs.getTimestamp("deleted_at")).orElse(rs.getTimestamp("created_at")).toInstant());}
    private Set<Permission> activePermissions(AuthPrincipal actor, UUID fileId) {
        EnumSet<Permission> result = EnumSet.noneOf(Permission.class);
        jdbc.queryForList("""
                SELECT DISTINCT p.permission FROM file_permissions p
                JOIN stored_files f ON f.tenant_id=p.tenant_id AND f.id=p.file_id
                WHERE p.tenant_id=? AND p.file_id=? AND p.user_id=? AND p.revoked_at IS NULL
                  AND (p.expires_at IS NULL OR p.expires_at>statement_timestamp())
                  AND (p.permission<>'DOWNLOAD' OR NOT f.download_restricted)
                """, String.class, actor.tenantId(), fileId, actor.userId())
                .forEach(value -> result.add(Permission.valueOf(value)));
        return Set.copyOf(result);
    }
    private CommandResult command(AuthPrincipal actor, String key, String commandType, UUID fileId) {
        // A newly created file has no row to lock. Serialize each actor's key before reading its result.
        String identity = actor.tenantId() + ":" + actor.userId() + ":" + key;
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, identity);
        CommandResult replay = jdbc.query("""
                SELECT c.file_id, c.version_no, c.command_type, v.base_version
                FROM document_command_results c
                LEFT JOIN file_versions v ON v.tenant_id=c.tenant_id AND v.file_id=c.file_id
                    AND v.version_no=c.version_no
                WHERE c.tenant_id=? AND c.actor_user_id=? AND c.idempotency_key=?
                """, (rs, row) -> new CommandResult(rs.getObject("file_id", UUID.class), rs.getInt("version_no"),
                        rs.getString("command_type"), rs.getObject("base_version", Integer.class)),
                actor.tenantId(), actor.userId(), key).stream().findFirst().orElse(null);
        if (replay != null && (!replay.commandType().equals(commandType)
                || fileId != null && !fileId.equals(replay.fileId()))) throw keyConflict();
        return replay;
    }

    private ResponseStatusException keyConflict() {
        return conflict("DOCUMENT_COMMAND_CONFLICT: 请为新的文档操作使用独立请求标识");
    }
    private void grantOwner(AuthPrincipal actor,UUID fileId,Permission p){jdbc.update("INSERT INTO file_permissions(tenant_id,file_id,user_id,permission,source_type,source_id,subject_type,subject_id,granted_by,delegated,source_explanation) VALUES(?,?,?,?, 'OWNER',?,'USER',?,?,TRUE,'OWNER')",actor.tenantId(),fileId,actor.userId(),p.name(),fileId,actor.userId(),actor.userId());}
    private void grantOwner(UUID tenantId,UUID fileId,UUID userId,Permission p){jdbc.update("INSERT INTO file_permissions(tenant_id,file_id,user_id,permission,source_type,source_id,subject_type,subject_id,granted_by,delegated,source_explanation) VALUES(?,?,?,?, 'OWNER',?,'USER',?,?,TRUE,'OWNER') ON CONFLICT(file_id,user_id,permission,source_type,source_id) DO UPDATE SET revoked_at=NULL,granted_at=CURRENT_TIMESTAMP",tenantId,fileId,userId,p.name(),fileId,userId,userId);}
    private void insertNativeVersion(AuthPrincipal actor, UUID fileId, int version, int baseVersion, String save,
            String data, int size, String hash) {
        jdbc.update("""
                INSERT INTO file_versions(tenant_id,file_id,version_no,storage_name,media_type,size_bytes,sha256,
                    created_by,document_content,base_version,save_source)
                SELECT tenant_id,id,?,?,media_type,?,?,?,?::jsonb,?,? FROM stored_files WHERE tenant_id=? AND id=?
                """, version, nativeVersionName(fileId, version), size, hash, actor.userId(), data, baseVersion, save,
                actor.tenantId(), fileId);
        jdbc.update("UPDATE stored_files SET current_version=?,size_bytes=?,sha256=? WHERE tenant_id=? AND id=?",
                version, size, hash, actor.tenantId(), fileId);
        jdbc.update("DELETE FROM file_access_tickets WHERE tenant_id=? AND file_id=?", actor.tenantId(), fileId);
    }
    private Map<String,Object> template(AuthPrincipal actor,UUID id,Kind kind){return jdbc.query("SELECT document_kind,content_json FROM document_templates WHERE tenant_id=? AND id=? AND active=TRUE",(rs,row)->{if(!rs.getString("document_kind").equals(kind.name()))throw bad("DOCUMENT_TEMPLATE_KIND_MISMATCH: 模板格式不匹配");return map(rs.getString("content_json"));},actor.tenantId(),id).stream().findFirst().orElseThrow(()->notFound("DOCUMENT_TEMPLATE_NOT_FOUND: 模板不存在"));}
    private Map<String,Object> safeContent(Kind kind,Map<String,Object> content){if(kind==Kind.EXTERNAL_OFFICE)throw unavailable("DOCUMENT_OFFICE_UNAVAILABLE: 外部格式必须通过适配器");if(kind==Kind.BINARY)throw bad("DOCUMENT_BINARY_CREATE_UNSUPPORTED: 二进制文件请使用安全上传接口");Map<String,Object> safe=content==null?Map.of():Map.copyOf(content);String data=json(safe);if(data.getBytes(StandardCharsets.UTF_8).length>2*1024*1024)throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"DOCUMENT_CONTENT_TOO_LARGE: 文档超过 2 MiB");if(kind==Kind.HAOCHAT_RICH_TEXT){Object raw=safe.get("blocks");if(!(raw instanceof List<?> blocks)||blocks.size()>500||blocks.stream().anyMatch(v->!(v instanceof String s)||s.length()>10_000))throw bad("DOCUMENT_CONTENT_INVALID: 富文本 blocks 必须为不超过 500 个、每段不超过 10000 字的字符串");}if(kind==Kind.HAOCHAT_TABLE){Object rawColumns=safe.get("columns"),rawRows=safe.get("rows");if(!(rawColumns instanceof List<?> columns)||columns.isEmpty()||columns.size()>50||columns.stream().anyMatch(v->!(v instanceof String s)||s.isBlank()||s.length()>200)||!(rawRows instanceof List<?> rows)||rows.size()>5000||rows.stream().anyMatch(v->!(v instanceof List<?> row)||row.size()!=columns.size()||row.stream().anyMatch(cell->!(cell instanceof String s)||s.length()>10_000)))throw bad("DOCUMENT_CONTENT_INVALID: 表格必须为 1-50 列、最多 5000 行且每格不超过 10000 字");}return safe;}
    private void requireScope(AuthPrincipal actor,String type,UUID id){if("PERSONAL".equals(type)){if(id!=null)throw bad("DOCUMENT_SCOPE_INVALID: 个人空间不需要 ID");return;}if(id==null)throw bad("DOCUMENT_SCOPE_REQUIRED: 需要空间 ID");if("GROUP".equals(type)){if(groups.members(actor,id).stream().noneMatch(m->m.userId().equals(actor.userId())))throw notFound("DOCUMENT_SCOPE_NOT_FOUND: 群空间不存在");return;}var space=organization.businessSpaces(actor).stream().filter(s->s.id().equals(id)&&"ACTIVE".equals(s.status())&&"MEMBER".equals(s.membershipStatus())).findFirst();if(space.isEmpty())throw notFound("DOCUMENT_SCOPE_NOT_FOUND: 业务空间不存在或无权访问");}
    private TargetFolder targetFolder(AuthPrincipal actor,UUID folderId){var rows=jdbc.query("SELECT id,space_type,space_id,created_by FROM document_folders WHERE tenant_id=? AND id=? AND status='ACTIVE'",(rs,row)->new TargetFolder(rs.getObject("id",UUID.class),rs.getString("space_type"),rs.getObject("space_id",UUID.class),rs.getObject("created_by",UUID.class)),actor.tenantId(),folderId);if(rows.isEmpty())throw notFound("DOCUMENT_FOLDER_NOT_FOUND: 文件夹不存在");TargetFolder folder=rows.getFirst();if("PERSONAL".equals(folder.spaceType())&&!folder.createdBy().equals(actor.userId()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"DOCUMENT_FOLDER_WRITE_DENIED: 无目标文件夹写入权限");requireScope(actor,folder.spaceType(),folder.spaceId());return folder;}

    private String errorCode(ResponseStatusException failure){String reason=failure.getReason();if(reason==null||reason.isBlank())return "DOCUMENT_ITEM_DENIED";int separator=reason.indexOf(':');String candidate=(separator<0?reason:reason.substring(0,separator)).trim();return candidate.matches("[A-Z0-9_]+")?candidate:"DOCUMENT_ITEM_DENIED";}
    private void requireFolder(AuthPrincipal actor, UUID folderId, String type, UUID spaceId) {
        Boolean allowed = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM document_folders
                    WHERE tenant_id = ? AND id = ? AND space_type = ? AND space_id IS NOT DISTINCT FROM ?
                      AND status = 'ACTIVE' AND (space_type <> 'PERSONAL' OR created_by = ?))
                """, Boolean.class, actor.tenantId(), folderId, type, spaceId, actor.userId());
        if (!Boolean.TRUE.equals(allowed)) throw notFound("DOCUMENT_FOLDER_NOT_FOUND: 文件夹不存在");
    }
    private List<UUID> subjectUsers(AuthPrincipal actor,SubjectType type,UUID id){return switch(type){case USER->{var matches=organization.directory(actor,null,null).stream().filter(m->m.id().equals(id)).map(OrganizationService.Member::id).toList();if(matches.isEmpty())throw notFound("DOCUMENT_GRANT_SUBJECT_NOT_FOUND: 用户不存在");yield matches;}case DEPARTMENT->{if(organization.departments(actor).stream().noneMatch(d->d.id().equals(id)&&"ACTIVE".equals(d.status())))throw notFound("DOCUMENT_GRANT_SUBJECT_NOT_FOUND: 部门不存在");yield organization.directory(actor,null,id).stream().map(OrganizationService.Member::id).toList();}case GROUP->{List<UUID> users=groups.members(actor,id).stream().map(GroupService.Member::userId).toList();if(users.isEmpty())throw notFound("DOCUMENT_GRANT_SUBJECT_NOT_FOUND: 群不存在");yield users;}case BUSINESS_SPACE->{List<UUID> users=organization.businessSpaceMemberUserIds(actor,id);if(users.isEmpty())throw notFound("DOCUMENT_GRANT_SUBJECT_NOT_FOUND: 业务空间不存在或无成员");yield users;}case ROLE->{if(organization.roles(actor).stream().noneMatch(r->r.id().equals(id)))throw notFound("DOCUMENT_GRANT_SUBJECT_NOT_FOUND: 角色不存在");List<UUID> users=organization.assignments(actor).stream().filter(a->a.roleId().equals(id)).map(OrganizationService.Assignment::userId).distinct().toList();yield users;}};}
    private String source(SubjectType type){return type==SubjectType.USER?"MANUAL":type.name();}
    private String space(String v){String s=v==null?"":v.trim().toUpperCase(Locale.ROOT);if(!Set.of("PERSONAL","GROUP","BUSINESS_SPACE").contains(s))throw bad("DOCUMENT_SPACE_INVALID: 空间类型无效");return s;}
    private String sensitivity(String v){String s=v==null?"INTERNAL":v.trim().toUpperCase(Locale.ROOT);if(!Set.of("PUBLIC","INTERNAL","CONFIDENTIAL","RESTRICTED").contains(s))throw bad("DOCUMENT_SENSITIVITY_INVALID: 密级无效");return s;}
    private String cleanName(String v,int max){String s=v==null?"":v.trim();if(s.isBlank()||s.length()>max||s.contains("/")||s.contains("\\"))throw bad("DOCUMENT_NAME_INVALID: 名称无效");return s;}
    private void requireKey(String k){if(k==null||k.isBlank()||k.length()>120)throw bad("DOCUMENT_IDEMPOTENCY_INVALID: 幂等键无效");}
    private void audit(AuthPrincipal a,String action,UUID id,String requestId,Map<String,Object> metadata){audit.append(a,action,"DOCUMENT",id.toString(),requestId,metadata);}
    private String etag(UUID id, int version, String hash) {
        if (hash == null || !hash.matches("[0-9a-fA-F]{64}")) throw damagedContent();
        return '"' + id.toString() + ":" + version + ":" + hash.substring(0, 12).toLowerCase(Locale.ROOT) + '"';
    }

    private Map<String, Object> storedNativeContent(Kind kind, String data) {
        if (data == null) throw damagedContent();
        try {
            return safeContent(kind, map(data));
        } catch (RuntimeException invalidStoredContent) {
            // Stored data is not a client input error; never echo parser fragments or document text.
            throw damagedContent();
        }
    }

    private ResponseStatusException damagedContent() {
        return new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                "DOCUMENT_INTEGRITY_FAILED: 文档内容或校验信息异常，请联系管理员核对");
    }
    private String sha256(byte[] data){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));}catch(Exception e){throw new IllegalStateException(e);}}
    private String nativeVersionName(UUID fileId,int version){return fileId+"-v"+version+".native";}
    private PurgeFile deletedFileForPurge(AuthPrincipal actor,UUID fileId){return jdbc.query("SELECT f.current_version,f.legal_hold,f.retention_until FROM stored_files f JOIN file_permissions p ON p.tenant_id=f.tenant_id AND p.file_id=f.id WHERE f.tenant_id=? AND f.id=? AND f.status='DELETED' AND p.user_id=? AND p.permission='PURGE' AND p.revoked_at IS NULL AND(p.expires_at IS NULL OR p.expires_at>CURRENT_TIMESTAMP)",(rs,row)->new PurgeFile(rs.getInt("current_version"),rs.getBoolean("legal_hold"),rs.getTimestamp("retention_until")==null?null:rs.getTimestamp("retention_until").toInstant()),actor.tenantId(),fileId,actor.userId()).stream().findFirst().orElseThrow(()->notFound("DOCUMENT_NOT_FOUND: 回收站文档不存在或无权彻底删除"));}
    private record CommandResult(UUID fileId, int versionNo, String commandType, Integer baseVersion) { }
    private record PurgeFile(int currentVersion,boolean legalHold,Instant retentionUntil){}
    private record TargetFolder(UUID id,String spaceType,UUID spaceId,UUID createdBy){}
    private String json(Object v){try{return json.writeValueAsString(v);}catch(JacksonException e){throw bad("DOCUMENT_CONTENT_INVALID: 内容无法序列化");}}
    private Map<String,Object> map(String v){if(v==null)return Map.of();try{return json.readValue(v,new TypeReference<Map<String,Object>>(){});}catch(JacksonException e){throw new IllegalStateException("文档内容损坏",e);}}
    private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}private ResponseStatusException notFound(String m){return new ResponseStatusException(HttpStatus.NOT_FOUND,m);}private ResponseStatusException conflict(String m){return new ResponseStatusException(HttpStatus.CONFLICT,m);}private ResponseStatusException unavailable(String m){return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,m);}
}
