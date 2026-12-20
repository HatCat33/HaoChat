package com.haochat.file.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

class LocalFileWriterTest {
    @TempDir Path root;
    private final UUID tenant = UUID.randomUUID();

    @BeforeEach
    void transaction() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
    }

    @AfterEach
    void clear() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void collisionNeverOverwritesOrDeletesAnExistingBlob() throws Exception {
        Path existing = root.resolve(tenant.toString()).resolve("existing.bin");
        Files.createDirectories(existing.getParent());
        Files.writeString(existing, "previous committed bytes");
        assertThrows(IOException.class, () -> new LocalFileWriter(root)
                .write(tenant, "existing.bin", new ByteArrayResource(new byte[] {1, 2, 3})));
        assertThat(Files.readString(existing)).isEqualTo("previous committed bytes");
        try (var files = Files.list(existing.getParent())) {
            assertThat(files.toList()).containsExactly(existing);
        }
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);
        assertThat(Files.exists(existing)).isTrue();
    }

    @Test
    void pathsCannotEscapeTheTenantDirectory() {
        var writer = new LocalFileWriter(root);
        var source = new ByteArrayResource(new byte[] {1});
        assertThrows(IOException.class, () -> writer.write(tenant, "../outside.bin", source));
        assertThrows(IOException.class, () -> writer.write(tenant, root.resolve("absolute.bin").toString(), source));
        assertThrows(IOException.class, () -> writer.copy(tenant, "../outside.bin", "copy.bin", 1, "0".repeat(64)));
        assertThat(Files.exists(root.resolve("outside.bin"))).isFalse();
    }

    @Test
    void committedAndUnknownTransactionsRetainTheirWrittenObjects() throws Exception {
        Path committed = root.resolve(tenant.toString()).resolve("commit.bin");
        new LocalFileWriter(root).write(tenant, "commit.bin", new ByteArrayResource(new byte[] {1, 2, 3}));
        complete(TransactionSynchronization.STATUS_COMMITTED);
        assertThat(Files.readAllBytes(committed)).containsExactly(1, 2, 3);
        Path uncertain = root.resolve(tenant.toString()).resolve("uncertain.bin");
        new LocalFileWriter(root).write(tenant, "uncertain.bin", new ByteArrayResource(new byte[] {4, 5}));
        complete(TransactionSynchronization.STATUS_UNKNOWN);
        assertThat(Files.readAllBytes(uncertain)).containsExactly(4, 5);
    }

    @Test
    void rollbackRemovesOnlyTheCopyAndPreservesItsSource() throws Exception {
        Path source = root.resolve(tenant.toString()).resolve("source.bin");
        Files.createDirectories(source.getParent());
        Files.writeString(source, "immutable original");
        new LocalFileWriter(root).copy(tenant, "source.bin", "copy.bin", Files.size(source), digest(source));
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);
        assertThat(Files.readString(source)).isEqualTo("immutable original");
        assertThat(Files.exists(source.resolveSibling("copy.bin"))).isFalse();
    }

    @Test
    void copyChecksHashAndSizeBeforePublishingAndKeepsOnlyItsSourceOnFailure() throws Exception {
        Path source = root.resolve(tenant.toString()).resolve("source.bin");
        Files.createDirectories(source.getParent());
        Files.writeString(source, "source");
        var writer = new LocalFileWriter(root);
        String correct = digest(source);
        for (long size : new long[] {0, Files.size(source) - 1, Files.size(source) + 1}) {
            assertThrows(IOException.class, () -> writer.copy(tenant, "source.bin", "copy.bin", size, correct));
        }
        for (String hash : new String[] {null, "", "invalid", "0".repeat(64)}) {
            assertThrows(IOException.class,
                    () -> writer.copy(tenant, "source.bin", "copy.bin", Files.size(source), hash));
        }
        try (var files = Files.list(source.getParent())) { assertThat(files.toList()).containsExactly(source); }
        assertThat(Files.readString(source)).isEqualTo("source");
        writer.copy(tenant, "source.bin", "copy.bin", Files.size(source), correct.toUpperCase(java.util.Locale.ROOT));
        complete(TransactionSynchronization.STATUS_COMMITTED);
        assertThat(Files.readString(source.resolveSibling("copy.bin"))).isEqualTo("source");
    }

    private static String digest(Path source) throws Exception {
        return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(Files.readAllBytes(source)));
    }

    @Test
    void writesWithoutADatabaseTransactionAreRejectedBeforeIo() throws Exception {
        clear();
        assertThrows(IllegalStateException.class, () -> new LocalFileWriter(root)
                .write(tenant, "unowned.bin", new ByteArrayResource(new byte[] {1})));
        try (var files = Files.list(root)) { assertThat(files.count()).isZero(); }
    }

    private void complete(int status) {
        TransactionSynchronizationUtils.invokeAfterCompletion(
                TransactionSynchronizationManager.getSynchronizations(), status);
        TransactionSynchronizationManager.clearSynchronization();
        TransactionSynchronizationManager.initSynchronization();
    }
}
