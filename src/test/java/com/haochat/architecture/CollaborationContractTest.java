package com.haochat.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.haochat.file.DocumentCollaborationService;
import com.haochat.file.SecureFileController;
import com.haochat.file.SecureFileService;
import com.haochat.file.api.SecureFileAccess;
import com.haochat.group.GroupService;
import com.haochat.notification.NotificationService;
import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

class CollaborationContractTest {
    private static Map<String, Object> spec;

    @BeforeAll
    static void parseContract() throws IOException {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try (var source = CollaborationContractTest.class.getResourceAsStream("/static/openapi/haochat-v1.yaml")) {
            assertThat(source).isNotNull();
            spec = new Yaml(new SafeConstructor(options)).load(source);
        }
    }

    @Test
    void responsePropertiesTrackThePublishedRecords() {
        assertProperties("SecureFileDescriptor", SecureFileAccess.FileDescriptor.class);
        assertProperties("FileCopyRequest", SecureFileController.CopyRequest.class);
        assertProperties("FileTicketRequest", SecureFileController.TicketRequest.class);
        assertProperties("FilePermissionRequest", SecureFileController.PermissionRequest.class);
        assertProperties("FileAccessTicket", SecureFileService.AccessTicket.class);
        assertProperties("GroupPoll", GroupService.GroupPoll.class);
        assertProperties("GroupPollOption", GroupService.PollOption.class);
        assertProperties("CollectionTask", GroupService.CollectionTask.class);
        assertProperties("CollectionField", GroupService.CollectionField.class);
        assertProperties("CollectionFieldInput", GroupService.CollectionFieldInput.class);
        assertProperties("CollectionSubmission", GroupService.CollectionSubmission.class);
        assertProperties("GroupCheckIn", GroupService.GroupCheckIn.class);
        assertProperties("GroupCheckInRecord", GroupService.CheckInRecord.class);
        assertProperties("GroupCheckInMakeupRequest", GroupService.CheckInMakeupRequest.class);
        assertProperties("GroupWorkspaceSummary", GroupService.GroupWorkspaceSummary.class);
        assertProperties("GroupTaskSummary", GroupService.GroupTaskSummary.class);
        assertProperties("GroupTaskLink", GroupService.GroupTaskLink.class);
        assertProperties("DocumentDraft", DocumentCollaborationService.Draft.class);
        assertProperties("DocumentContent", DocumentCollaborationService.Content.class);
        assertProperties("NotificationItem", NotificationService.Notification.class);
        assertThat((List<?>) field("components", "schemas", "NotificationItem", "required"))
                .noneMatch("groupId"::equals);
    }

    @Test
    void cloudPreconditionRemainsOptionalAndConflictsAreDocumented() {
        assertThat(field("paths", "/documents/{documentId}/draft", "get", "responses", "404", "description").toString())
                .contains("RESOURCE_NOT_FOUND", "DOCUMENT_DRAFT_NOT_FOUND");
        assertThat((List<?>) field("components", "schemas", "DocumentWrite", "required"))
                .noneMatch("expectedDraftKey"::equals);
        assertThat(field("components", "schemas", "DocumentWrite", "properties", "expectedDraftKey", "maxLength"))
                .isEqualTo(120);
        Map.of("draft", "put", "save", "post").forEach((action, method) -> {
            var path = "/documents/{documentId}/" + action;
            assertThat(field("paths", path, method, "responses", "409", "description").toString())
                    .contains("DOCUMENT_DRAFT_CONFLICT", "DOCUMENT_VERSION_CONFLICT");
            assertThat(field("paths", path, method, "requestBody", "content", "application/json", "schema", "$ref"))
                    .isEqualTo("#/components/schemas/DocumentWrite");
        });
    }

    @Test
    void directAndGroupContextUseTheSameReadOnlyContract() {
        for (String prefix : List.of("/groups/{groupId}", "/messaging/conversations/{conversationId}")) {
            String path = prefix + "/messages/{messageId}/context";
            assertThat(field("paths", path, "get", "responses", "200", "$ref"))
                    .isEqualTo("#/components/responses/MessageContext");
            assertThat(field("paths", path, "get", "responses", "404")).isNotNull();
        }
        assertThat(field("components", "responses", "MessageContext")).isNotNull();
    }

    @Test
    void nativeDocumentsCannotUseBinaryWriteContracts() {
        for (String path : List.of("/files/{fileId}/copies", "/files/{fileId}/versions",
                "/files/{fileId}/versions/{versionNo}/restore")) {
            assertThat(field("paths", path, "post", "responses", "409", "description").toString())
                    .contains("RESOURCE_CONFLICT", "BINARY", "文档中心");
            assertThat(field("paths", path, "post", "responses", "404")).isNotNull();
        }
        assertThat(field("paths", "/files/{fileId}/versions", "post", "requestBody", "content",
                "multipart/form-data", "schema", "properties", "file", "format")).isEqualTo("binary");
    }

    @Test
    void downloadPolicyDenialIsDocumentedAtBothFileEntryPoints() {
        for (var entry : Map.of("/files/{fileId}/access-ticket", "post", "/files/{fileId}/content", "get").entrySet()) {
            assertThat(field("paths", entry.getKey(), entry.getValue(), "responses", "403", "description").toString())
                    .contains("ACCESS_DENIED");
            assertThat(field("paths", entry.getKey(), entry.getValue(), "responses", "404")).isNotNull();
        }
    }

    private static void assertProperties(String name, Class<?> model) {
        var properties = (Map<?, ?>) field("components", "schemas", name, "properties");
        var expected = Arrays.stream(model.getRecordComponents()).map(RecordComponent::getName).toList();
        assertThat(properties.keySet().stream().map(Object::toString).toList())
                .containsExactlyInAnyOrderElementsOf(expected);
    }

    private static Object field(String... segments) {
        Object value = spec;
        for (String segment : segments) {
            value = ((Map<?, ?>) value).get(segment);
            assertThat(value).as("Missing contract entry %s", segment).isNotNull();
        }
        return value;
    }
}
