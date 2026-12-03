package com.haochat.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

class ModuleBoundariesTest {

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.haochat");

    @Test
    void featureModulesMustNotDependOnOtherFeatureModuleInternals() {
        noClasses()
                .that().resideInAPackage("com.haochat..api..")
                .should().dependOnClassesThat().resideInAPackage("com.haochat..internal..")
                .check(classes);
    }

    @Test
    void groupModuleMustUseMessagingPublicApi() {
        noClasses()
                .that().resideInAPackage("com.haochat.group..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.haochat.messaging",
                        "com.haochat.messaging.application..",
                        "com.haochat.messaging.domain..",
                        "com.haochat.messaging.infrastructure..",
                        "com.haochat.messaging.internal..",
                        "com.haochat.messaging.web..")
                .check(classes);
    }

    @Test
    void featureModulesMustUseFileAndNotificationPublicApis() {
        noClasses()
                .that().resideInAnyPackage("com.haochat.group..", "com.haochat.messaging..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.haochat.file", "com.haochat.file.internal..", "com.haochat.notification",
                        "com.haochat.notification.internal..")
                .check(classes);
    }

    @Test
    void collaborationModuleMustUseMessagingAndGroupPublicApis() {
        noClasses()
                .that().resideInAPackage("com.haochat.collaboration..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.haochat.messaging", "com.haochat.group")
                .check(classes);
    }

    @Test
    void onlyInfrastructureMayDependOnSpringJdbc() {
        noClasses()
                .that().resideOutsideOfPackages("com.haochat..infrastructure..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework.jdbc..", "javax.sql..", "java.sql..")
                .check(classes);
    }

    @Test
    void applicationPortsMustNotExtendInfrastructureImplementations() {
        noClasses()
                .that().resideOutsideOfPackages("com.haochat..infrastructure..")
                .should().dependOnClassesThat().resideInAPackage("com.haochat..infrastructure..")
                .check(classes);
    }

    @Test
    void controllersAndApplicationServicesMustNotContainSql() throws IOException {
        Path root = Path.of("src", "main", "java", "com", "haochat");
        List<String> sqlTokens = List.of("SELECT ", "INSERT INTO", "DELETE FROM", "JdbcTemplate",
                "JdbcOperations");
        try (var paths = Files.walk(root)) {
            List<Path> violations = paths.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.toString().contains("infrastructure"))
                    .filter(path -> path.getFileName().toString().endsWith("Controller.java")
                            || path.getFileName().toString().endsWith("Service.java"))
                    .filter(path -> containsAny(path, sqlTokens)).toList();
            org.assertj.core.api.Assertions.assertThat(violations)
                    .as("Controller 和应用 Service 不得包含 SQL 或 JDBC 类型")
                    .isEmpty();
        }
    }

    @Test
    void physicalTablesMustOnlyBeAccessedByTheirOwningModule() throws IOException {
        Path root = Path.of("src", "main", "java", "com", "haochat");
        Map<String, List<String>> ownership = Map.of(
                "identity", List.of("users", "tenants"),
                "organization", List.of("departments", "department_memberships"),
                "collaboration", List.of("tenant_message_policies"),
                "shared" + java.io.File.separator + "audit", List.of("audit_events"));
        try (var paths = Files.walk(root)) {
            List<String> violations = paths.filter(path -> path.toString().endsWith(".java"))
                    .flatMap(path -> ownership.entrySet().stream()
                            .filter(entry -> containsPhysicalTable(path, entry.getValue())
                                    && !path.toString().contains(java.io.File.separator + entry.getKey()
                                            + java.io.File.separator))
                            .map(entry -> path + " -> " + entry.getValue()))
                    .toList();
            org.assertj.core.api.Assertions.assertThat(violations)
                    .as("非所属模块不得直接访问物理表，应使用公开端口或稳定投影")
                    .isEmpty();
        }
    }

    @Test
    void identityReadProjectionsMustBeVersionedByFlyway() throws IOException {
        String migration = Files.readString(Path.of("src", "main", "resources", "db", "migration",
                "V27__identity_public_projections.sql"));
        org.assertj.core.api.Assertions.assertThat(migration)
                .contains("CREATE VIEW identity_user_projection")
                .contains("CREATE VIEW identity_tenant_projection");
    }

    private boolean containsAny(Path path, List<String> tokens) {
        try {
            String source = Files.readString(path);
            return tokens.stream().anyMatch(source::contains);
        } catch (IOException exception) {
            throw new IllegalStateException("无法检查源码：" + path, exception);
        }
    }

    private boolean containsPhysicalTable(Path path, List<String> tables) {
        try {
            String source = Files.readString(path).toLowerCase(java.util.Locale.ROOT);
            return tables.stream().anyMatch(table -> source.matches("(?s).*\\b(from|join|update|insert\\s+into|delete\\s+from)\\s+"
                    + java.util.regex.Pattern.quote(table) + "\\b.*"));
        } catch (IOException exception) {
            throw new IllegalStateException("无法检查源码：" + path, exception);
        }
    }
}
