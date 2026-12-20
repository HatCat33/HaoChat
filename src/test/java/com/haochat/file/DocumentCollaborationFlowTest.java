package com.haochat.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.file.DocumentCollaborationService.Kind;
import com.haochat.file.DocumentCollaborationService.SubjectType;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import com.haochat.group.GroupService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"management.health.redis.enabled=false",
        "haochat.files.storage-path=target/test-document-files"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DocumentCollaborationFlowTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired IdentityService identity;
    @Autowired DocumentCollaborationService documents;
    @Autowired SecureFileService files;
    @Autowired GroupService groups;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    @BeforeEach
    void clean() {
        jdbc.execute("TRUNCATE TABLE tenants CASCADE");
        jdbc.execute("DELETE FROM audit_events");
    }

    @Test
    void nativeDocumentsSupportDraftConflictImmutableVersionsRestoreAndControlledOpenWith() {
        Users users = users("doc-native");
        var created = documents.create(users.owner(), "项目方案", Kind.HAOCHAT_RICH_TEXT,
                Map.of("blocks", List.of("第一版")), null, "PERSONAL", null, null, "INTERNAL", "create",
                "request");
        assertThat(documents.create(users.owner(), "重复", Kind.HAOCHAT_RICH_TEXT,
                Map.of("blocks", List.of("ignored")), null, "PERSONAL", null, null, "INTERNAL", "create",
                "retry").id()).isEqualTo(created.id());

        documents.saveDraft(users.owner(), created.id(), 1, Map.of("blocks", List.of("草稿")), "draft", "request");
        assertThat(documents.draft(users.owner(), created.id()).content()).containsEntry("blocks", List.of("草稿"));
        var versionTwo = documents.save(users.owner(), created.id(), 1, Map.of("blocks", List.of("第二版")),
                "MANUAL_SAVE", "save-2", "request");
        assertThat(versionTwo.version()).isEqualTo(2);
        assertThat(documents.save(users.owner(), created.id(), 1, Map.of("blocks", List.of("ignored")),
                "MANUAL_SAVE", "save-2", "retry").version()).isEqualTo(2);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.save(users.owner(), created.id(), 1, Map.of("blocks", List.of("冲突")),
                        "AUTO_SAVE", "stale", "request")).getReason()).contains("DOCUMENT_VERSION_CONFLICT");
        assertThat(documents.versions(users.owner(), created.id())).extracting(DocumentCollaborationService.Version::versionNo)
                .containsExactly(2, 1);
        assertThat(jdbc.queryForList("SELECT storage_name FROM file_versions WHERE file_id=? ORDER BY version_no",
                String.class, created.id())).containsExactly(created.id() + "-v1.native", created.id() + "-v2.native");

        var restored = documents.restoreVersion(users.owner(), created.id(), 1, "restore", "request");
        assertThat(restored.version()).isEqualTo(3);
        assertThat(restored.content()).containsEntry("blocks", List.of("第一版"));
        var openWith = documents.openWith(users.owner(), created.id(), "open-with");
        assertThat(new String(files.content(users.owner(), created.id(), Permission.DOWNLOAD, openWith.ticket(),
                "download").bytes())).contains("第一版");
        documents.classify(users.owner(), created.id(), "CONFIDENTIAL", true, true, true, "classify");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.openWith(users.owner(), created.id(), "blocked")).getStatusCode().value())
                .isEqualTo(403);
    }

    @Test
    void anotherDeviceCannotReplaceOrClearMyNewerDraftOnTheSameFormalVersion() {
        Users users = users("doc-draft-lock");
        var actor = users.owner();
        UUID id = createText(actor, "草稿", "create-draft").id();
        UUID other = createText(actor, "其他文档", "other-draft").id();
        Map<String, Object> one = Map.of("blocks", List.of("第一份修改"));
        Map<String, Object> two = Map.of("blocks", List.of("其他设备的修改"));
        documents.saveDraft(actor, id, 1, one, "first", "", "first-write");
        var replay = documents.saveDraft(actor, id, 1, one, "first", "", "first-retry");
        assertThat(replay.content()).isEqualTo(one);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.saveDraft(actor, other, 1, one, "first", "", "other-file")).getStatusCode().value())
                .isEqualTo(409);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.saveDraft(actor, id, 1, two, "first", "first", "reuse")).getStatusCode().value())
                .isEqualTo(409);
        documents.saveDraft(actor, id, 1, two, "second", "first", "device-two");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.saveDraft(actor, id, 1, one, "third", "first", "late-draft")).getReason())
                .startsWith("DOCUMENT_DRAFT_CONFLICT");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.save(actor, id, 1, one, "MANUAL_SAVE", "save", "first", "late-save")).getReason())
                .startsWith("DOCUMENT_DRAFT_CONFLICT");
        assertThat(documents.draft(actor, id).content()).isEqualTo(two);
        assertThat(documents.versions(actor, id)).hasSize(1);
        documents.grant(actor, id, SubjectType.USER, users.member().userId(), Set.of(Permission.VIEW_METADATA,
                Permission.PREVIEW, Permission.EDIT_CONTENT), Instant.now().plus(1, ChronoUnit.HOURS), false, "member");
        documents.saveDraft(users.member(), id, 1, one, "second", "", "separate-user");
        assertThat(documents.save(actor, id, 1, two, "MANUAL_SAVE", "save", "second", "reviewed").version()).isEqualTo(2);
        assertThat(documents.save(actor, id, 1, two, "MANUAL_SAVE", "save", "second", "retry").version()).isEqualTo(2);
        assertThat(documents.draft(users.member(), id).content()).isEqualTo(one);
        assertThat(assertThrows(ResponseStatusException.class, () -> documents.draft(actor, id)).getStatusCode().value())
                .isEqualTo(404);
    }

    @Test
    void restoreUsesTheReviewedVersionAndRejectsUnrelatedReplays() {
        var actor = users("doc-reviewed").owner();
        var first = createText(actor, "审阅稿", "review-1");
        var other = createText(actor, "其他文档", "review-2");
        var body = Map.<String, Object>of("blocks", List.of("最新修改"));
        documents.save(actor, first.id(), 1, body, "MANUAL_SAVE", "review-save", "update");
        documents.saveDraft(actor, first.id(), 2, body, "current-draft", "update-draft");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.saveDraft(actor, first.id(), 1, Map.of("blocks", List.of("旧草稿")),
                        "stale-draft", "late-draft")).getReason()).contains("DOCUMENT_VERSION_CONFLICT");
        assertThat(documents.draft(actor, first.id()).content()).isEqualTo(body);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.restoreVersion(actor, first.id(), 1, 1, "stale-restore", "stale"))
                .getReason()).contains("DOCUMENT_VERSION_CONFLICT");
        assertThat(documents.content(actor, first.id(), null, "verify").content()).isEqualTo(body);
        assertThat(documents.restoreVersion(actor, first.id(), 1, 2, "restore-1", "restore").version()).isEqualTo(3);
        assertThat(documents.restoreVersion(actor, first.id(), 1, 2, "restore-1", "retry").version()).isEqualTo(3);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.restoreVersion(actor, first.id(), 2, 3, "restore-1", "wrong-source"))
                .getReason()).contains("DOCUMENT_COMMAND_CONFLICT");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.save(actor, other.id(), 1, body, "MANUAL_SAVE", "review-save", "wrong-file"))
                .getReason()).contains("DOCUMENT_COMMAND_CONFLICT");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.save(actor, first.id(), 3, body, "MANUAL_SAVE", "restore-1", "wrong-action"))
                .getReason()).contains("DOCUMENT_COMMAND_CONFLICT");
        assertThat(documents.versions(actor, first.id())).hasSize(3);
        assertThat(documents.versions(actor, other.id())).hasSize(1);
    }

    @Test
    void simultaneousSavesCommitOnlyOnceAndReportVersionConflict() throws Exception {
        var actor = users("doc-simultaneous").owner();
        var file = createText(actor, "并行保存", "concurrent-create");
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (int base = 1; base <= 2; base++) {
                int version = base;
                var ready = new CyclicBarrier(2);
                var requests = List.of("A", "B").stream().map(client -> pool.submit(() -> {
                    ready.await(10, TimeUnit.SECONDS);
                    String key = version == 1 ? "same-command" : "new-" + client;
                    try {
                        return documents.save(actor, file.id(), version, Map.of("blocks", List.of(key)),
                                "MANUAL_SAVE", key, "save-" + client).version();
                    } catch (ResponseStatusException failure) {
                        assertThat(failure.getReason()).contains("DOCUMENT_VERSION_CONFLICT");
                        return failure.getStatusCode().value();
                    }
                })).toList();
                var outcomes = List.of(requests.get(0).get(20, TimeUnit.SECONDS), requests.get(1).get(20, TimeUnit.SECONDS));
                if (version == 1) assertThat(outcomes).containsExactly(2, 2);
                else assertThat(outcomes).containsExactlyInAnyOrder(3, 409);
            }
        }
        assertThat(documents.versions(actor, file.id())).hasSize(3);
    }

    @Test
    void eachContentReadRequiresPreviewAndOnlyPastSaveReceiptsRequireHistoryAccess() {
        Users users = users("doc-history");
        UUID id = createText(users.owner(), "版本授权", "make-history").id();
        var member = users.member();
        var expiry = Instant.now().plus(1, ChronoUnit.HOURS);
        documents.grant(users.owner(), id, SubjectType.USER, member.userId(), Set.of(Permission.VIEW_METADATA,
                Permission.PREVIEW, Permission.EDIT_CONTENT, Permission.CREATE_VERSION), expiry, false, "writer");
        var text = Map.<String, Object>of("blocks", List.of("修改"));
        var saved = documents.save(member, id, 1, text, "MANUAL_SAVE", "write-first", "request");
        assertThat(documents.save(member, id, 1, text, "MANUAL_SAVE", "write-first", "retry").version())
                .isEqualTo(saved.version());
        assertThat(assertThrows(ResponseStatusException.class, () -> documents.content(member, id, 1, "past"))
                .getStatusCode().value()).isEqualTo(404);
        documents.save(users.owner(), id, 2, text, "MANUAL_SAVE", "write-next", "request");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.save(member, id, 1, text, "MANUAL_SAVE", "write-first", "late"))
                .getStatusCode().value()).isEqualTo(404);
        documents.grant(users.owner(), id, SubjectType.USER, member.userId(), Set.of(Permission.VERSION_READ),
                expiry, false, "grant-history");
        assertThat(documents.content(member, id, 2, "past").version()).isEqualTo(2);
        documents.revoke(users.owner(), id, SubjectType.USER, member.userId(), Set.of(Permission.PREVIEW), "no-body");
        assertThat(documents.versions(member, id)).hasSize(3);
        assertThat(assertThrows(ResponseStatusException.class, () -> documents.content(member, id, 2, "past"))
                .getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void grantsExpireRevokeAndCrossTenantAccessStaysInvisible() {
        Users users = users("doc-grants");
        Users other = users("doc-other");
        var document = createText(users.owner(), "授权文档", "grant-doc");
        documents.grant(users.owner(), document.id(), SubjectType.USER, users.member().userId(),
                Set.of(Permission.VIEW_METADATA, Permission.PREVIEW), Instant.now().plus(1, ChronoUnit.HOURS), false,
                "grant");
        assertThat(documents.content(users.member(), document.id(), null, "member").fileId()).isEqualTo(document.id());
        assertThat(documents.explain(users.member(), document.id()).stream()
                .filter(e -> e.permission() == Permission.PREVIEW).findFirst().orElseThrow().allowed()).isTrue();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.content(other.owner(), document.id(), null, "cross-tenant"))
                .getStatusCode().value()).isEqualTo(404);

        documents.revoke(users.owner(), document.id(), SubjectType.USER, users.member().userId(),
                Set.of(Permission.PREVIEW), "revoke");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.content(users.member(), document.id(), null, "revoked"))
                .getStatusCode().value()).isEqualTo(404);
        documents.grant(users.owner(), document.id(), SubjectType.USER, users.member().userId(),
                Set.of(Permission.PREVIEW), Instant.now().plus(1, ChronoUnit.HOURS), false, "grant-again");
        jdbc.update("UPDATE file_permissions SET expires_at=CURRENT_TIMESTAMP-INTERVAL '1 second' WHERE file_id=? "
                + "AND user_id=? AND permission='PREVIEW'", document.id(), users.member().userId());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.content(users.member(), document.id(), null, "expired"))
                .getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void batchPartialResultsLegalHoldPurgeOwnershipAndExternalShareAreControlled() {
        Users users = users("doc-lifecycle");
        var first = createText(users.owner(), "可删除", "first");
        var second = createText(users.owner(), "不可删除", "second");
        documents.grant(users.owner(), first.id(), SubjectType.USER, users.member().userId(),
                Set.of(Permission.VIEW_METADATA, Permission.DELETE), null, false, "grant-delete");
        var batch = documents.batch(users.member(), "SOFT_DELETE", List.of(first.id(), second.id()), null,
                null, "DELETE", "batch");
        assertThat(batch.items()).extracting(DocumentCollaborationService.BatchItem::success)
                .containsExactly(true, false);

        var protectedDocument = createText(users.owner(), "法务保全文档", "protected");
        files.protect(users.owner(), protectedDocument.id(), null, true, true, "hold");
        files.softDelete(users.owner(), protectedDocument.id(), "DELETE", "delete-held");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.purgePreview(users.owner(), protectedDocument.id(), "preview-held"))
                .getReason()).contains("DOCUMENT_PURGE_BLOCKED");
        files.restore(users.owner(), protectedDocument.id(), "restore-held");
        files.protect(users.owner(), protectedDocument.id(), null, false, true, "release-hold");
        files.softDelete(users.owner(), protectedDocument.id(), "DELETE", "delete-ready");
        var preview = documents.purgePreview(users.owner(), protectedDocument.id(), "preview");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.purge(users.owner(), protectedDocument.id(), preview.confirmationToken(), "WRONG",
                        "purge-wrong")).getStatusCode().value()).isEqualTo(400);
        documents.purge(users.owner(), protectedDocument.id(), preview.confirmationToken(), "PURGE_DOCUMENT",
                "purge");
        assertThat(jdbc.queryForObject("SELECT status FROM stored_files WHERE id=?", String.class,
                protectedDocument.id())).isEqualTo("PURGED");

        var ownership = createText(users.owner(), "组织文档", "ownership");
        documents.transferOwnership(users.owner(), ownership.id(), users.member().userId(), "TRANSFER_OWNERSHIP",
                "transfer");
        assertThat(jdbc.queryForObject("SELECT owner_user_id FROM stored_files WHERE id=?", UUID.class,
                ownership.id())).isEqualTo(users.member().userId());
        assertThat(documents.content(users.member(), ownership.id(), null, "new-owner").fileId())
                .isEqualTo(ownership.id());

        var external = createText(users.owner(), "外发文档", "external");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.authorizeExternalShare(users.owner(), external.id(), "APR-001", "供应商A",
                        Instant.now().plus(1, ChronoUnit.HOURS), "disabled")).getStatusCode().value()).isEqualTo(403);
        files.updatePolicy(users.owner(), true, true, "enable-external");
        var share = documents.authorizeExternalShare(users.owner(), external.id(), "APR-001", "供应商A",
                Instant.now().plus(1, ChronoUnit.HOURS), "authorize");
        assertThat(share.deliveryState()).isEqualTo("NOT_DELIVERED");
        assertThat(documents.revokeExternalShare(users.owner(), external.id(), share.id(),
                "REVOKE_EXTERNAL_SHARE", "revoke-share").status()).isEqualTo("REVOKED");
    }

    @Test
    void officeAdapterAndInvalidNativeStructuresFailClosed() {
        Users users = users("doc-office");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.create(users.owner(), "外部文档", Kind.EXTERNAL_OFFICE, Map.of(), null,
                        "PERSONAL", null, null, "INTERNAL", "office", "request"))
                .getStatusCode().value()).isEqualTo(503);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.create(users.owner(), "坏表格", Kind.HAOCHAT_TABLE,
                        Map.of("columns", List.of("A", "B"), "rows", List.of(List.of("only-one"))), null,
                        "PERSONAL", null, null, "INTERNAL", "bad-table", "request"))
                .getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void unauthenticatedDocumentCenterIsRejected() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/documents"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
    }

    @Test
    void documentCenterViewsAreAuthorizedTenantSafeAndDuplicateFree() throws Exception {
        Users users = users("doc-center");
        Users other = users("doc-center-other");
        var recent = createText(users.owner(), "最近文档", "center-recent");
        var mine = createText(users.owner(), "我的文档", "center-mine");
        documents.favorite(users.owner(), mine.id(), true, "favorite");
        documents.grant(users.owner(), recent.id(), SubjectType.USER, users.owner().userId(),
                Set.of(Permission.VIEW_METADATA), null, true, "duplicate-visible-source");

        var group = groups.create(users.owner(), "文档群", List.of(users.member().userId()), "create-group");
        var groupDocument = documents.create(users.owner(), "群文档", Kind.HAOCHAT_RICH_TEXT,
                Map.of("blocks", List.of("群内容")), null, "GROUP", group.id(), null, "INTERNAL",
                "group-document", "request");
        UUID spaceId = UUID.randomUUID();
        jdbc.update("INSERT INTO business_spaces(id,tenant_id,name,description,visibility,join_rule,created_by) "
                + "VALUES(?,?,?,?,?,?,?)", spaceId, users.owner().tenantId(), "文档空间", "协作", "TENANT",
                "OPEN", users.owner().userId());
        jdbc.update("INSERT INTO business_space_members(tenant_id,space_id,user_id,role,joined_by) "
                + "VALUES(?,?,?,'ADMIN',?)", users.owner().tenantId(), spaceId, users.owner().userId(),
                users.owner().userId());
        var spaceDocument = createText(users.owner(), "空间文档", "space-document");
        jdbc.update("UPDATE stored_files SET space_type='BUSINESS_SPACE',space_id=? WHERE tenant_id=? AND id=?",
                spaceId, users.owner().tenantId(), spaceDocument.id());
        var trashed = createText(users.owner(), "回收站文档", "center-trash");
        files.softDelete(users.owner(), trashed.id(), "DELETE", "trash");
        createText(other.owner(), "跨租户秘密", "other-secret");

        assertThat(documents.center(users.owner(), DocumentCollaborationService.CenterView.RECENT,
                null, null, null, 50, "recent")).extracting(DocumentCollaborationService.Document::id)
                .contains(recent.id(), mine.id()).doesNotHaveDuplicates().doesNotContain(trashed.id());
        assertThat(documents.center(users.owner(), DocumentCollaborationService.CenterView.MINE,
                null, null, null, 50, "mine")).extracting(DocumentCollaborationService.Document::id)
                .contains(recent.id(), mine.id()).doesNotContain(trashed.id());
        assertThat(documents.center(users.owner(), DocumentCollaborationService.CenterView.GROUP,
                group.id(), null, null, 50, "group")).extracting(DocumentCollaborationService.Document::id)
                .containsExactly(groupDocument.id());
        assertThat(documents.center(users.owner(), DocumentCollaborationService.CenterView.BUSINESS_SPACE,
                spaceId, null, null, 50, "space")).extracting(DocumentCollaborationService.Document::id)
                .containsExactly(spaceDocument.id());
        assertThat(documents.center(users.owner(), DocumentCollaborationService.CenterView.FAVORITES,
                null, null, null, 50, "favorites")).extracting(DocumentCollaborationService.Document::id)
                .containsExactly(mine.id());
        assertThat(documents.center(users.owner(), DocumentCollaborationService.CenterView.TRASH,
                null, null, null, 50, "trash")).extracting(DocumentCollaborationService.Document::id)
                .containsExactly(trashed.id());
        assertThat(documents.center(users.owner(), DocumentCollaborationService.CenterView.SEARCH,
                null, null, "最近", 50, "search")).extracting(DocumentCollaborationService.Document::id)
                .containsExactly(recent.id());
        assertThat(documents.center(other.owner(), DocumentCollaborationService.CenterView.SEARCH,
                null, null, "最近", 50, "cross-search")).isEmpty();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.center(other.owner(), DocumentCollaborationService.CenterView.GROUP,
                        group.id(), null, null, 50, "cross-group")).getStatusCode().value()).isEqualTo(404);

        for (String view : List.of("RECENT", "MINE", "FAVORITES", "TRASH")) {
            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/documents")
                            .param("view", view).header("Authorization", "Bearer " + users.ownerToken()))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
        }
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/documents")
                        .param("view", "GROUP").param("scopeId", group.id().toString())
                        .header("Authorization", "Bearer " + users.ownerToken()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$[0].id")
                        .value(groupDocument.id().toString()));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/documents")
                        .param("view", "BUSINESS_SPACE").param("scopeId", spaceId.toString())
                        .header("Authorization", "Bearer " + users.ownerToken()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$[0].id")
                        .value(spaceDocument.id().toString()));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/documents")
                        .param("view", "SEARCH").param("query", "最近")
                        .header("Authorization", "Bearer " + users.ownerToken()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$[0].id")
                        .value(recent.id().toString()));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/documents")
                        .param("view", "GROUP").param("scopeId", group.id().toString())
                        .header("Authorization", "Bearer " + other.ownerToken()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound());
    }

    @Test
    void personalFolderLookupAndPlacementStayWithTheCreatorEvenForAdministrators() {
        Users users = users("doc-private-folder");
        var root = documents.createFolder(users.member(), "PERSONAL", null, null, "个人项目", "root");
        var child = documents.createFolder(users.member(), "PERSONAL", null, root.id(), "草案", "child");
        assertThat(documents.folders(users.member(), "PERSONAL", null, root.id())).containsExactly(child);
        assertThat(documents.folders(users.owner(), "PERSONAL", null, null)).isEmpty();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.folders(users.owner(), "PERSONAL", null, root.id()))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.createFolder(users.owner(), "PERSONAL", null, root.id(), "子目录", "new-child"))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.create(users.owner(), "文件", Kind.HAOCHAT_RICH_TEXT, Map.of("blocks", List.of("内容")),
                        null, "PERSONAL", null, root.id(), "INTERNAL", "other-folder", "new-document"))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(documents.folders(users.member(), "PERSONAL", null, root.id())).containsExactly(child);
    }

    @Test
    void batchMoveValidatesTargetBeforeMutationAndMovesToAuthorizedFolder() {
        Users users = users("doc-move");
        Users other = users("doc-move-other");
        var document = createText(users.owner(), "待移动", "move-document");
        var folder = documents.createFolder(users.owner(), "PERSONAL", null, null, "目标目录", "folder");
        var otherFolder = documents.createFolder(other.owner(), "PERSONAL", null, null, "跨租户目录", "folder");

        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.batch(users.owner(), "MOVE", List.of(document.id()), null, null, null,
                        "move-missing"))
                .getStatusCode().value()).isEqualTo(400);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.batch(users.owner(), "MOVE", List.of(document.id()), UUID.randomUUID(), null, null,
                        "move-invalid")).getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> documents.batch(users.owner(), "MOVE", List.of(document.id()), otherFolder.id(), null, null,
                        "move-cross")).getStatusCode().value()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT folder_id FROM stored_files WHERE id=?", UUID.class,
                document.id())).isNull();

        var moved = documents.batch(users.owner(), "MOVE", List.of(document.id()), folder.id(), null, null,
                "move-valid");
        assertThat(moved.items()).singleElement().satisfies(item -> assertThat(item.success()).isTrue());
        assertThat(jdbc.queryForObject("SELECT folder_id FROM stored_files WHERE id=?", UUID.class,
                document.id())).isEqualTo(folder.id());
    }

    @Test
    void batchDownloadAndGrantReturnPerItemResultsWithoutExpandingPermissions() {
        Users users = users("doc-batch-new");
        Users other = users("doc-batch-new-other");
        var downloadable = createText(users.owner(), "可下载", "batch-downloadable");
        var denied = createText(users.owner(), "不可下载", "batch-denied");
        documents.grant(users.owner(), downloadable.id(), SubjectType.USER, users.member().userId(),
                Set.of(Permission.VIEW_METADATA, Permission.DOWNLOAD), null, false, "grant-download");

        var downloads = documents.batch(users.member(), "DOWNLOAD", List.of(downloadable.id(), denied.id()),
                null, null, null, "batch-download");
        assertThat(downloads.items()).extracting(DocumentCollaborationService.BatchItem::success)
                .containsExactly(true, false);
        assertThat(downloads.items().get(1).errorCode()).isEqualTo("DOCUMENT_ITEM_DENIED");
        var access = (DocumentCollaborationService.DownloadAccess) downloads.items().getFirst().result();
        assertThat(access.ticket()).isNotBlank();
        assertThat(new String(files.content(users.member(), downloadable.id(), Permission.DOWNLOAD, access.ticket(),
                "consume-ticket").bytes())).contains("内容");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> files.content(users.owner(), downloadable.id(), Permission.DOWNLOAD, access.ticket(),
                        "wrong-identity")).getStatusCode().value()).isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_batch_results WHERE message LIKE ?",
                Integer.class, "%" + access.ticket() + "%")).isZero();

        var grantSpec = new DocumentCollaborationService.BatchGrant(SubjectType.USER, users.member().userId(),
                Set.of(Permission.VIEW_METADATA, Permission.PREVIEW), Instant.now().plus(1, ChronoUnit.HOURS), false);
        var grants = documents.batch(users.owner(), "GRANT", List.of(downloadable.id(), denied.id()), null,
                grantSpec, null, "batch-grant");
        assertThat(grants.items()).allSatisfy(item -> {
            assertThat(item.success()).isTrue();
            assertThat(item.result()).isInstanceOf(DocumentCollaborationService.Grant.class);
        });
        assertThat(documents.content(users.member(), denied.id(), null, "granted-preview").fileId())
                .isEqualTo(denied.id());

        var otherDocument = createText(other.owner(), "其他租户文档", "other-batch-document");
        var partialGrant = documents.batch(users.owner(), "GRANT", List.of(downloadable.id(), otherDocument.id()),
                null, grantSpec, null, "batch-grant-partial");
        assertThat(partialGrant.items()).extracting(DocumentCollaborationService.BatchItem::success)
                .containsExactly(true, false);

        var crossTenant = new DocumentCollaborationService.BatchGrant(SubjectType.USER, other.member().userId(),
                Set.of(Permission.VIEW_METADATA), Instant.now().plus(1, ChronoUnit.HOURS), false);
        var failed = documents.batch(users.owner(), "GRANT", List.of(downloadable.id()), null, crossTenant,
                null, "batch-grant-cross");
        assertThat(failed.items()).singleElement().satisfies(item -> {
            assertThat(item.success()).isFalse();
            assertThat(item.errorCode()).isEqualTo("DOCUMENT_GRANT_SUBJECT_NOT_FOUND");
        });
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM file_permissions WHERE tenant_id=? AND file_id=? "
                + "AND user_id=?", Integer.class, users.owner().tenantId(), downloadable.id(),
                other.member().userId())).isZero();

        var expired = new DocumentCollaborationService.BatchGrant(SubjectType.USER, users.member().userId(),
                Set.of(Permission.VIEW_METADATA), Instant.now().minusSeconds(1), false);
        var expiredResult = documents.batch(users.owner(), "GRANT", List.of(downloadable.id()), null, expired,
                null, "batch-grant-expired");
        assertThat(expiredResult.items()).singleElement().satisfies(item -> {
            assertThat(item.success()).isFalse();
            assertThat(item.errorCode()).isEqualTo("DOCUMENT_GRANT_EXPIRY_INVALID");
        });

        var limited = createText(users.owner(), "受限授权", "limited-grant");
        documents.grant(users.owner(), limited.id(), SubjectType.USER, users.member().userId(),
                Set.of(Permission.VIEW_METADATA, Permission.MANAGE_PERMISSIONS), null, false, "limited-source");
        var delegated = new DocumentCollaborationService.BatchGrant(SubjectType.USER, users.owner().userId(),
                Set.of(Permission.VIEW_METADATA), null, true);
        var delegatedResult = documents.batch(users.member(), "GRANT", List.of(limited.id()), null, delegated,
                null, "batch-grant-delegated");
        assertThat(delegatedResult.items()).singleElement().satisfies(item -> {
            assertThat(item.success()).isFalse();
            assertThat(item.errorCode()).isEqualTo("DOCUMENT_DELEGATION_DENIED");
        });
    }

    @Test
    void documentBatchAndTemplateHttpContractsExposeStableSemantics() throws Exception {
        Users users = users("doc-http-contract");
        Users other = users("doc-http-contract-other");
        var document = createText(users.owner(), "HTTP 文档", "http-document");
        var validFolder = documents.createFolder(users.owner(), "PERSONAL", null, null, "有效目录", "folder");
        var deniedFolder = documents.createFolder(users.member(), "PERSONAL", null, null, "成员目录", "folder");
        var crossTenantFolder = documents.createFolder(other.owner(), "PERSONAL", null, null, "跨租户目录", "folder");

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/documents/batch")
                        .header("Authorization", "Bearer " + users.ownerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchJson("MOVE", document.id(), null, null)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("DOCUMENT_TARGET_REQUIRED")));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/documents/batch")
                        .header("Authorization", "Bearer " + users.ownerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchJson("MOVE", document.id(), UUID.randomUUID(), null)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("DOCUMENT_FOLDER_NOT_FOUND")));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/documents/batch")
                        .header("Authorization", "Bearer " + users.ownerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchJson("MOVE", document.id(), crossTenantFolder.id(), null)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("DOCUMENT_FOLDER_NOT_FOUND")));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/documents/batch")
                        .header("Authorization", "Bearer " + users.ownerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchJson("MOVE", document.id(), deniedFolder.id(), null)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("DOCUMENT_FOLDER_WRITE_DENIED")));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/documents/batch")
                        .header("Authorization", "Bearer " + users.ownerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchJson("MOVE", document.id(), validFolder.id(), null)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.operation")
                        .value("MOVE"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].success")
                        .value(true));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/documents/batch")
                        .header("Authorization", "Bearer " + users.ownerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchJson("DOWNLOAD", document.id(), null, null)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].result.ticket")
                        .isNotEmpty())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].result.versionNo")
                        .value(1))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].result.storageUrl")
                        .doesNotExist());

        Map<String, Object> grant = Map.of("subjectType", "USER", "subjectId", users.member().userId(),
                "permissions", List.of("VIEW_METADATA", "PREVIEW"), "delegated", false);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/documents/batch")
                        .header("Authorization", "Bearer " + users.ownerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchJson("GRANT", document.id(), null, grant)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].success")
                        .value(true))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].result.subjectType")
                        .value("USER"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].result.permissions")
                        .isArray());

        String templateBody = objectMapper.writeValueAsString(Map.of("name", "制度模板",
                "kind", "HAOCHAT_RICH_TEXT", "content", Map.of("blocks", List.of("模板内容"))));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/documents/templates")
                        .header("Authorization", "Bearer " + users.memberToken())
                        .contentType(MediaType.APPLICATION_JSON).content(templateBody))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/documents/templates")
                        .header("Authorization", "Bearer " + users.ownerToken())
                        .contentType(MediaType.APPLICATION_JSON).content(templateBody))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.name")
                        .value("制度模板"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.kind")
                        .value("HAOCHAT_RICH_TEXT"));
    }

    private String batchJson(String operation, UUID fileId, UUID targetId, Map<String, Object> grant) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("operation", operation);
        body.put("fileIds", List.of(fileId));
        if (targetId != null) body.put("targetId", targetId);
        if (grant != null) body.put("grant", grant);
        return objectMapper.writeValueAsString(body);
    }

    private DocumentCollaborationService.Document createText(AuthPrincipal owner, String name, String key) {
        return documents.create(owner, name, Kind.HAOCHAT_RICH_TEXT, Map.of("blocks", List.of("内容")), null,
                "PERSONAL", null, null, "INTERNAL", key, "request");
    }

    private Users users(String code) {
        var bootstrap = identity.bootstrap(code, code, "owner", "管理员", "strong-password-1", "boot");
        AuthPrincipal owner = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "owner", "管理员",
                "TENANT_ADMIN");
        var member = identity.createUser(owner, "member", "成员", "strong-password-2", "member");
        String ownerToken = identity.login(code, "owner", "strong-password-1", "owner-login").tokens().accessToken();
        String memberToken = identity.login(code, "member", "strong-password-2", "member-login").tokens().accessToken();
        return new Users(owner, new AuthPrincipal(owner.tenantId(), member.id(), "member", "成员", "MEMBER"),
                ownerToken, memberToken);
    }

    private record Users(AuthPrincipal owner, AuthPrincipal member, String ownerToken, String memberToken) { }
}
