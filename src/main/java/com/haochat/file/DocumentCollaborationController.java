package com.haochat.file;

import com.haochat.file.DocumentCollaborationService.*;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthContext;
import com.haochat.shared.api.RequestIdFilter;
import com.haochat.shared.audit.AuditQueryPort;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/documents")
public class DocumentCollaborationController {
    private final DocumentCollaborationService service; public DocumentCollaborationController(DocumentCollaborationService s){service=s;}
    @GetMapping List<Document> center(@RequestParam(defaultValue="RECENT") CenterView view,@RequestParam(required=false) UUID scopeId,@RequestParam(required=false) UUID folderId,@RequestParam(required=false) String query,@RequestParam(defaultValue="50") int limit,HttpServletRequest r){return service.center(AuthContext.require(r),view,scopeId,folderId,query,limit,rid(r));}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) Document create(@Valid @RequestBody Create b,HttpServletRequest r){return service.create(AuthContext.require(r),b.name(),b.kind(),b.content(),b.templateId(),b.spaceType(),b.spaceId(),b.folderId(),b.sensitivity(),b.idempotencyKey(),rid(r));}
    @GetMapping("/{id}/content") Content content(@PathVariable UUID id,@RequestParam(required=false) Integer version,HttpServletRequest r){return service.content(AuthContext.require(r),id,version,rid(r));}
    @PutMapping("/{id}/draft")
    Draft draft(@PathVariable UUID id, @Valid @RequestBody Save body, HttpServletRequest request) {
        return service.saveDraft(AuthContext.require(request), id, body.baseVersion(), body.content(),
                body.idempotencyKey(), body.expectedDraftKey(), rid(request));
    }
    @GetMapping("/{id}/draft") Draft draft(@PathVariable UUID id,HttpServletRequest r){return service.draft(AuthContext.require(r),id);}
    @PostMapping("/{id}/save")
    Content save(@PathVariable UUID id, @Valid @RequestBody Save body, HttpServletRequest request) {
        return service.save(AuthContext.require(request), id, body.baseVersion(), body.content(), body.saveSource(),
                body.idempotencyKey(), body.expectedDraftKey(), rid(request));
    }
    @GetMapping("/{id}/versions") List<Version> versions(@PathVariable UUID id,HttpServletRequest r){return service.versions(AuthContext.require(r),id);}
    @PostMapping("/{id}/versions/{version}/restore")
    Content restore(@PathVariable UUID id, @PathVariable int version, @Valid @RequestBody Restore body,
            HttpServletRequest request) {
        return service.restoreVersion(AuthContext.require(request), id, version, body.expectedVersion(),
                body.idempotencyKey(), rid(request));
    }
    @PutMapping("/{id}/favorite") Document favorite(@PathVariable UUID id,@RequestBody Favorite b,HttpServletRequest r){return service.favorite(AuthContext.require(r),id,b.favorite(),rid(r));}
    @PostMapping("/{id}/grants") Grant grant(@PathVariable UUID id,@Valid @RequestBody GrantRequest b,HttpServletRequest r){return service.grant(AuthContext.require(r),id,b.subjectType(),b.subjectId(),b.permissions(),b.expiresAt(),b.delegated(),rid(r));}
    @DeleteMapping("/{id}/grants") Grant revoke(@PathVariable UUID id,@Valid @RequestBody GrantRequest b,HttpServletRequest r){return service.revoke(AuthContext.require(r),id,b.subjectType(),b.subjectId(),b.permissions(),rid(r));}
    @GetMapping("/{id}/permissions/explanation") List<PermissionExplanation> explain(@PathVariable UUID id,HttpServletRequest r){return service.explain(AuthContext.require(r),id);}
    @PostMapping("/batch") BatchResult batch(@Valid @RequestBody Batch b,HttpServletRequest r){BatchGrant grant=b.grant()==null?null:new BatchGrant(b.grant().subjectType(),b.grant().subjectId(),b.grant().permissions(),b.grant().expiresAt(),b.grant().delegated());return service.batch(AuthContext.require(r),b.operation(),b.fileIds(),b.targetId(),grant,b.confirmation(),rid(r));}
    @PostMapping("/{id}/office-session") com.haochat.file.api.ExternalOfficeAdapter.OfficeSession office(@PathVariable UUID id,HttpServletRequest r){return service.officeSession(AuthContext.require(r),id,rid(r));}
    @PutMapping("/{id}/classification") Document classify(@PathVariable UUID id,@Valid @RequestBody Classification b,HttpServletRequest r){return service.classify(AuthContext.require(r),id,b.sensitivity(),b.downloadRestricted(),b.openWithRestricted(),b.watermarkEnabled(),rid(r));}
    @PostMapping("/{id}/open-with") OpenWithTicket openWith(@PathVariable UUID id,HttpServletRequest r){return service.openWith(AuthContext.require(r),id,rid(r));}
    @PostMapping("/{id}/ownership-transfer") Document transfer(@PathVariable UUID id,@Valid @RequestBody OwnershipTransfer b,HttpServletRequest r){return service.transferOwnership(AuthContext.require(r),id,b.newOwnerUserId(),b.confirmation(),rid(r));}
    @PostMapping("/{id}/purge-preview") PurgePreview purgePreview(@PathVariable UUID id,HttpServletRequest r){return service.purgePreview(AuthContext.require(r),id,rid(r));}
    @DeleteMapping("/{id}/purge") @ResponseStatus(HttpStatus.NO_CONTENT) void purge(@PathVariable UUID id,@Valid @RequestBody Purge b,HttpServletRequest r){service.purge(AuthContext.require(r),id,b.confirmationToken(),b.confirmation(),rid(r));}
    @PostMapping("/{id}/external-shares") ExternalShareAuthorization externalShare(@PathVariable UUID id,@Valid @RequestBody ExternalShare b,HttpServletRequest r){return service.authorizeExternalShare(AuthContext.require(r),id,b.approvalReference(),b.recipientHint(),b.expiresAt(),rid(r));}
    @DeleteMapping("/{id}/external-shares/{shareId}") ExternalShareAuthorization revokeShare(@PathVariable UUID id,@PathVariable UUID shareId,@Valid @RequestBody Confirmation b,HttpServletRequest r){return service.revokeExternalShare(AuthContext.require(r),id,shareId,b.confirmation(),rid(r));}
    @PostMapping("/folders") @ResponseStatus(HttpStatus.CREATED) Folder folder(@Valid @RequestBody FolderRequest b,HttpServletRequest r){return service.createFolder(AuthContext.require(r),b.spaceType(),b.spaceId(),b.parentId(),b.name(),rid(r));}
    @GetMapping("/folders") List<Folder> folders(@RequestParam String spaceType,@RequestParam(required=false) UUID spaceId,@RequestParam(required=false) UUID parentId,HttpServletRequest r){return service.folders(AuthContext.require(r),spaceType,spaceId,parentId);}
    @GetMapping("/templates") List<Template> templates(HttpServletRequest r){return service.templates(AuthContext.require(r));}
    @PostMapping("/templates") @ResponseStatus(HttpStatus.CREATED) Template template(@Valid @RequestBody TemplateRequest b,HttpServletRequest r){return service.createTemplate(AuthContext.require(r),b.name(),b.kind(),b.content(),rid(r));}
    private String rid(HttpServletRequest r){return (String)r.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);}
    record Create(@NotBlank @Size(max=255) String name,@NotNull Kind kind,@NotNull Map<String,Object> content,UUID templateId,@NotBlank String spaceType,UUID spaceId,UUID folderId,@NotBlank String sensitivity,@NotBlank @Size(max=120) String idempotencyKey){}
    record Save(@Min(1) int baseVersion, @NotNull Map<String, Object> content,
            @NotBlank @Size(max=20) String saveSource, @NotBlank @Size(max=120) String idempotencyKey,
            @Size(max=120) String expectedDraftKey) { }
    record Favorite(boolean favorite){}
    record GrantRequest(@NotNull SubjectType subjectType,@NotNull UUID subjectId,@NotEmpty Set<Permission> permissions,Instant expiresAt,boolean delegated){}
    record Batch(@NotBlank @Size(max=30) String operation,@NotEmpty @Size(max=100) List<UUID> fileIds,UUID targetId,@Valid BatchGrantRequest grant,@Size(max=80) String confirmation){}
    record BatchGrantRequest(@NotNull SubjectType subjectType,@NotNull UUID subjectId,@NotEmpty Set<Permission> permissions,Instant expiresAt,boolean delegated){}
    record FolderRequest(@NotBlank String spaceType,UUID spaceId,UUID parentId,@NotBlank @Size(max=160) String name){}
    record TemplateRequest(@NotBlank @Size(max=160) String name,@NotNull Kind kind,@NotNull Map<String,Object> content){}
    record Idempotent(@NotBlank @Size(max=120) String idempotencyKey){}
    record Restore(@NotBlank @Size(max = 120) String idempotencyKey, @Min(1) Integer expectedVersion) { }
    record Classification(@NotBlank String sensitivity,boolean downloadRestricted,boolean openWithRestricted,boolean watermarkEnabled){}
    record OwnershipTransfer(@NotNull UUID newOwnerUserId,@NotBlank String confirmation){}
    record Purge(@NotBlank String confirmationToken,@NotBlank String confirmation){}
    record ExternalShare(@NotBlank @Size(max=160) String approvalReference,@NotBlank @Size(max=160) String recipientHint,@NotNull Instant expiresAt){}
    record Confirmation(@NotBlank String confirmation){}
}

@RestController
@RequestMapping("/api/v1/admin/enterprise/documents")
class DocumentCollaborationAdminController {
    private final AuditQueryPort audit;

    DocumentCollaborationAdminController(AuditQueryPort audit) { this.audit = audit; }

    @GetMapping("/audit")
    List<AuditQueryPort.AuditRecord> audit(@RequestParam(defaultValue="100") int limit, HttpServletRequest request) {
        var actor = AuthContext.require(request);
        if (!actor.isTenantAdmin()) throw new org.springframework.web.server.ResponseStatusException(
                HttpStatus.FORBIDDEN, "需要企业管理员权限");
        return audit.documentEvents(actor.tenantId(), Math.max(1, Math.min(limit, 200)));
    }
}
