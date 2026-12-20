package com.haochat.file;

import com.haochat.file.api.SecureFileAccess;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/files")
public class SecureFileController {

    private final SecureFileService service;

    public SecureFileController(SecureFileService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    SecureFileAccess.FileDescriptor upload(@RequestPart("file") MultipartFile file, HttpServletRequest request) {
        return service.upload(principal(request), file, requestId(request));
    }

    @GetMapping
    List<SecureFileService.FileLibraryItem> library(
            @RequestParam(defaultValue = "AVAILABLE") String status, HttpServletRequest request) {
        return service.library(principal(request), status, requestId(request));
    }

    @GetMapping("/search")
    List<SecureFileService.FileLibraryItem> search(
            @RequestParam @NotBlank @Size(min = 2, max = 100) String query, HttpServletRequest request) {
        return service.search(principal(request), query, requestId(request));
    }

    @GetMapping("/{fileId}")
    SecureFileAccess.FileDescriptor metadata(@PathVariable UUID fileId, HttpServletRequest request) {
        return service.metadata(principal(request), fileId, requestId(request));
    }

    @PostMapping("/{fileId}/access-ticket")
    SecureFileService.AccessTicket ticket(@PathVariable UUID fileId, @Valid @RequestBody TicketRequest body,
            HttpServletRequest request) {
        return service.issueTicket(principal(request), fileId, body.action(), body.versionNo(), requestId(request));
    }

    @GetMapping("/{fileId}/versions")
    List<SecureFileService.FileVersion> versions(@PathVariable UUID fileId, HttpServletRequest request) {
        return service.versions(principal(request), fileId, requestId(request));
    }

    @PostMapping(path = "/{fileId}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    SecureFileAccess.FileDescriptor uploadVersion(@PathVariable UUID fileId,
            @RequestPart("file") MultipartFile file, HttpServletRequest request) {
        return service.uploadVersion(principal(request), fileId, file, requestId(request));
    }

    @PostMapping("/{fileId}/versions/{versionNo}/restore")
    @ResponseStatus(HttpStatus.CREATED)
    SecureFileAccess.FileDescriptor restoreVersion(@PathVariable UUID fileId, @PathVariable int versionNo,
            HttpServletRequest request) {
        return service.restoreVersion(principal(request), fileId, versionNo, requestId(request));
    }

    @PutMapping("/{fileId}/name")
    SecureFileAccess.FileDescriptor rename(@PathVariable UUID fileId, @Valid @RequestBody RenameRequest body,
            HttpServletRequest request) {
        return service.rename(principal(request), fileId, body.displayName(), requestId(request));
    }

    @PutMapping("/{fileId}/location")
    SecureFileAccess.FileDescriptor move(@PathVariable UUID fileId, @Valid @RequestBody MoveRequest body,
            HttpServletRequest request) {
        return service.move(principal(request), fileId, body.locationCode(), requestId(request));
    }

    @PostMapping("/{fileId}/copies")
    @ResponseStatus(HttpStatus.CREATED)
    SecureFileAccess.FileDescriptor copy(@PathVariable UUID fileId, @Valid @RequestBody CopyRequest body,
            HttpServletRequest request) {
        return service.copy(principal(request), fileId, body.displayName(), body.locationCode(), requestId(request));
    }

    @DeleteMapping("/{fileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void softDelete(@PathVariable UUID fileId, @Valid @RequestBody ConfirmationRequest body,
            HttpServletRequest request) {
        service.softDelete(principal(request), fileId, body.confirmation(), requestId(request));
    }

    @PostMapping("/{fileId}/restore")
    SecureFileAccess.FileDescriptor restore(@PathVariable UUID fileId, HttpServletRequest request) {
        return service.restore(principal(request), fileId, requestId(request));
    }

    @DeleteMapping("/{fileId}/purge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void purge(@PathVariable UUID fileId, @Valid @RequestBody ConfirmationRequest body,
            HttpServletRequest request) {
        service.purge(principal(request), fileId, body.confirmation(), requestId(request));
    }

    @PutMapping("/{fileId}/protection")
    SecureFileAccess.FileDescriptor protect(@PathVariable UUID fileId, @RequestBody ProtectionRequest body,
            HttpServletRequest request) {
        return service.protect(principal(request), fileId, body.retentionUntil(), body.legalHold(),
                body.watermarkEnabled(), requestId(request));
    }

    @PostMapping("/{fileId}/permissions")
    SecureFileAccess.FileDescriptor grant(@PathVariable UUID fileId, @Valid @RequestBody PermissionRequest body,
            HttpServletRequest request) {
        return service.grantManual(principal(request), fileId, body.userId(), body.permissions(), requestId(request));
    }

    @DeleteMapping("/{fileId}/permissions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID fileId, @Valid @RequestBody PermissionRequest body,
            HttpServletRequest request) {
        service.revokeManual(principal(request), fileId, body.userId(), body.permissions(), requestId(request));
    }

    @GetMapping("/policy")
    SecureFileService.FilePolicy policy(HttpServletRequest request) {
        return service.policy(principal(request));
    }

    @PutMapping("/policy")
    SecureFileService.FilePolicy updatePolicy(@RequestBody PolicyRequest body, HttpServletRequest request) {
        SecureFileService.FilePolicy current = service.policy(principal(request));
        return service.updatePolicy(principal(request),
                body.externalSharingEnabled() == null ? current.externalSharingEnabled() : body.externalSharingEnabled(),
                body.watermarkEnabled() == null ? current.watermarkEnabled() : body.watermarkEnabled(),
                body.retentionDays() == null ? current.retentionDays() : body.retentionDays(),
                body.dynamicWatermarkEnabled() == null ? current.dynamicWatermarkEnabled() : body.dynamicWatermarkEnabled(),
                body.externalOfficeEnabled() == null ? current.externalOfficeEnabled() : body.externalOfficeEnabled(),
                body.externalOfficeAdapter() == null ? current.externalOfficeAdapter() : body.externalOfficeAdapter(),
                requestId(request));
    }

    @GetMapping("/{fileId}/content")
    ResponseEntity<byte[]> content(@PathVariable UUID fileId, @RequestParam Permission action,
            @RequestParam @NotBlank String ticket, HttpServletRequest request) {
        SecureFileService.FileContent content = service.content(principal(request), fileId, action, ticket,
                requestId(request));
        ContentDisposition disposition = action == Permission.DOWNLOAD
                ? ContentDisposition.attachment().filename(content.displayName(), StandardCharsets.UTF_8).build()
                : ContentDisposition.inline().filename(content.displayName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store, max-age=0")
                .header("X-Content-Type-Options", "nosniff")
                .headers(headers -> {
                    if (content.watermark() != null) headers.set("X-HaoChat-Watermark",
                            Base64.getUrlEncoder().withoutPadding().encodeToString(
                                    content.watermark().getBytes(StandardCharsets.UTF_8)));
                })
                .contentType(MediaType.parseMediaType(content.mediaType()))
                .body(content.bytes());
    }

    private AuthPrincipal principal(HttpServletRequest request) {
        return AuthContext.require(request);
    }

    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }

    public record TicketRequest(@NotNull Permission action, Integer versionNo) { }
    public record RenameRequest(@NotBlank @Size(max = 255) String displayName) { }
    public record MoveRequest(@NotBlank String locationCode) { }
    public record CopyRequest(@NotBlank @Size(max = 255) String displayName, @NotBlank String locationCode) { }
    public record ConfirmationRequest(@NotBlank String confirmation) { }
    public record ProtectionRequest(Instant retentionUntil, boolean legalHold, boolean watermarkEnabled) { }
    public record PermissionRequest(@NotNull UUID userId, @NotNull @Size(min = 1) Set<Permission> permissions) { }
    public record PolicyRequest(Boolean externalSharingEnabled, Boolean watermarkEnabled,
            Integer retentionDays, Boolean dynamicWatermarkEnabled, Boolean externalOfficeEnabled,
            String externalOfficeAdapter) { }
}
