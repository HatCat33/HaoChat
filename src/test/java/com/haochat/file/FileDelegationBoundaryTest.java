package com.haochat.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.file.DocumentCollaborationService.Kind;
import com.haochat.file.DocumentCollaborationService.SubjectType;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class FileDelegationBoundaryTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");
    @TempDir static Path storage;
    @DynamicPropertySource
    static void storagePath(DynamicPropertyRegistry properties) {
        properties.add("haochat.files.storage-path", () -> storage.toString());
    }
    @Autowired SecureFileService files;
    @Autowired DocumentCollaborationService documents;
    @Autowired IdentityService identity;
    @Autowired JdbcTemplate jdbc;

    @Test
    void manualApiCannotBypassNonDelegatableDocumentGrant() {
        Fixture f = fixture(true);
        documents.grant(f.owner(), f.id(), SubjectType.USER, f.delegate().userId(), rights(), null, false, "limited");
        assertDeniedWithoutRecipientGrant(f, () -> files.grantManual(f.delegate(), f.id(), f.recipient(),
                List.of(Permission.DOWNLOAD), "manual-bypass"));
    }

    @Test
    void delegatableActionStillNeedsDelegatableManagementPermission() {
        Fixture f = fixture(true);
        documents.grant(f.owner(), f.id(), SubjectType.USER, f.delegate().userId(),
                Set.of(Permission.VIEW_METADATA, Permission.MANAGE_PERMISSIONS), null, false, "management");
        documents.grant(f.owner(), f.id(), SubjectType.USER, f.delegate().userId(),
                Set.of(Permission.DOWNLOAD), null, true, "action");
        assertDeniedWithoutRecipientGrant(f, () -> files.grantManual(f.delegate(), f.id(), f.recipient(),
                List.of(Permission.DOWNLOAD), "partial-delegation"));
    }

    @ParameterizedTest @ValueSource(strings = {"LATE", "UNBOUNDED", "MANUAL"})
    void boundedDelegationCannotCreateLongerOrPermanentRights(String mode) {
        Fixture f = fixture(true);
        Instant limit = Instant.now().plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MICROS);
        documents.grant(f.owner(), f.id(), SubjectType.USER, f.delegate().userId(), rights(), limit, true, "bounded");
        assertDeniedWithoutRecipientGrant(f, () -> {
            if (mode.equals("MANUAL")) files.grantManual(f.delegate(), f.id(), f.recipient(), List.of(Permission.DOWNLOAD), "manual");
            else documents.grant(f.delegate(), f.id(), SubjectType.USER, f.recipient(), Set.of(Permission.DOWNLOAD),
                    mode.equals("LATE") ? limit.plusSeconds(1) : null, false, "too-long");
        });
    }

    @Test
    void binaryOwnerCanGrantFromDocumentCenterWithoutRewritingHistoricalFlags() {
        Fixture f = fixture(false);
        jdbc.update("UPDATE file_permissions SET delegated=FALSE WHERE file_id=? AND source_type='OWNER'", f.id());
        assertThatCode(() -> documents.grant(f.owner(), f.id(), SubjectType.USER, f.recipient(),
                Set.of(Permission.VIEW_METADATA, Permission.DOWNLOAD), null, false, "owner-grant"))
                .doesNotThrowAnyException();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM file_permissions WHERE file_id=? AND user_id=?",
                Integer.class, f.id(), f.recipient())).isEqualTo(2);
    }

    @Test
    void validPermanentDelegateRecordsActualGrantorWithoutFurtherDelegation() {
        Fixture f = fixture(true);
        documents.grant(f.owner(), f.id(), SubjectType.USER, f.delegate().userId(), rights(), null, true, "delegate");
        files.grantManual(f.delegate(), f.id(), f.recipient(), List.of(Permission.DOWNLOAD), "manual");
        var granted = jdbc.queryForMap("SELECT granted_by,delegated,expires_at FROM file_permissions "
                + "WHERE file_id=? AND user_id=? AND permission='DOWNLOAD'", f.id(), f.recipient());
        assertThat(granted).containsEntry("granted_by", f.delegate().userId()).containsEntry("delegated", false)
                .containsEntry("expires_at", null);
    }

    @Test
    void explicitlyBoundedChildAtTheExactLimitRemainsAllowed() {
        Fixture f = fixture(true);
        Instant limit = Instant.now().plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MICROS);
        documents.grant(f.owner(), f.id(), SubjectType.USER, f.delegate().userId(), rights(), limit, true, "bounded");
        var granted = documents.grant(f.delegate(), f.id(), SubjectType.USER, f.recipient(),
                Set.of(Permission.DOWNLOAD), limit, false, "within-limit");
        assertThat(granted.expiresAt()).isEqualTo(limit);
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void stricterActionOrManagementDeadlineAlwaysWins(boolean shorterManagement) {
        Fixture f = fixture(true);
        Instant shortLimit = Instant.now().plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MICROS);
        documents.grant(f.owner(), f.id(), SubjectType.USER, f.delegate().userId(), rights(),
                shortLimit.plusSeconds(3600), true, "long");
        documents.grant(f.owner(), f.id(), SubjectType.USER, f.delegate().userId(),
                Set.of(shorterManagement ? Permission.MANAGE_PERMISSIONS : Permission.DOWNLOAD), shortLimit, true, "short");
        assertDeniedWithoutRecipientGrant(f, () -> documents.grant(f.delegate(), f.id(), SubjectType.USER, f.recipient(),
                Set.of(Permission.DOWNLOAD), shortLimit.plusSeconds(1), false, "exceeds-one-boundary"));
    }

    @Test
    void additionalPermanentButNonDelegatableGrantCannotExtendDelegation() {
        Fixture f = fixture(true);
        Instant limit = Instant.now().plus(1, ChronoUnit.HOURS);
        documents.grant(f.owner(), f.id(), SubjectType.USER, f.delegate().userId(), rights(), limit, true, "bounded");
        files.grantManual(f.owner(), f.id(), f.delegate().userId(), List.of(Permission.DOWNLOAD), "extra-direct-grant");
        assertDeniedWithoutRecipientGrant(f, () -> documents.grant(f.delegate(), f.id(), SubjectType.USER, f.recipient(),
                Set.of(Permission.DOWNLOAD), limit.plusSeconds(1), false, "cannot-combine-for-escalation"));
    }

    private void assertDeniedWithoutRecipientGrant(Fixture f, Runnable mutation) {
        assertThat(assertThrows(ResponseStatusException.class, mutation::run).getStatusCode().value()).isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM file_permissions WHERE file_id=? AND user_id=?",
                Integer.class, f.id(), f.recipient())).isZero();
    }

    private static Set<Permission> rights() {
        return Set.of(Permission.VIEW_METADATA, Permission.DOWNLOAD, Permission.MANAGE_PERMISSIONS);
    }

    private Fixture fixture(boolean nativeDocument) {
        String code = "grant-" + UUID.randomUUID().toString().substring(0, 8);
        var boot = identity.bootstrap(code, "Delegation fixture", "owner", "Owner", UUID.randomUUID().toString(), "bootstrap");
        var owner = new AuthPrincipal(boot.tenantId(), boot.userId(), "owner", "Owner", "TENANT_ADMIN");
        var member = identity.createUser(owner, "delegate", "Delegate", UUID.randomUUID().toString(), "delegate");
        var delegate = new AuthPrincipal(owner.tenantId(), member.id(), "delegate", "Delegate", member.role());
        var recipient = identity.createUser(owner, "recipient", "Recipient", UUID.randomUUID().toString(), "recipient");
        UUID id = nativeDocument ? documents.create(owner, "Native", Kind.HAOCHAT_RICH_TEXT,
                Map.of("blocks", List.of("fixture")), null, "PERSONAL", null, null, "INTERNAL", "create", "create").id()
                : files.upload(owner, new MockMultipartFile("file", "fixture.txt", "text/plain",
                        "fixture".getBytes(StandardCharsets.UTF_8)), "upload").id();
        return new Fixture(owner, delegate, recipient.id(), id);
    }

    private record Fixture(AuthPrincipal owner, AuthPrincipal delegate, UUID recipient, UUID id) { }
}
