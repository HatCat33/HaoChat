package com.haochat.file.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.InputStreamSource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Owns only blobs created by the current transaction; it never sweeps existing storage. */
final class LocalFileWriter {
    private static final Logger LOG = LoggerFactory.getLogger(LocalFileWriter.class);
    private final Path root;

    LocalFileWriter(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    String write(UUID tenantId, String storageName, InputStreamSource source) throws IOException {
        return write(tenantId, storageName, source, null);
    }

    private String write(UUID tenantId, String storageName, InputStreamSource source, ExpectedContent expected)
            throws IOException {
        requireTransaction();
        Path destination = location(tenantId, storageName);
        Path temporary = null;
        boolean reserved = false;
        boolean published = false;
        try {
            Files.createDirectories(destination.getParent());
            temporary = Files.createTempFile(destination.getParent(), "file-", ".upload");
            try (InputStream input = source.getInputStream()) {
                if (expected == null) Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
                else copyBounded(input, temporary, expected.size());
            }
            String sha256 = sha256(temporary);
            if (expected != null && (Files.size(temporary) != expected.size()
                    || !sha256.equalsIgnoreCase(expected.sha256()))) throw integrityFailure();
            // CREATE_NEW reserves the generated name, so an existing blob is never overwritten.
            Files.createFile(destination);
            reserved = true;
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) cleanup(destination);
                    else if (status == STATUS_UNKNOWN) {
                        // The database may have committed. Retain the blob until an isolated reconciliation.
                        LOG.warn("FILE_BLOB_TRANSACTION_UNKNOWN; isolated reconciliation required");
                    }
                }
            });
            published = true;
            return sha256;
        } finally {
            if (temporary != null) cleanup(temporary);
            if (reserved && !published) cleanup(destination);
        }
    }

    void copy(UUID tenantId, String sourceName, String destinationName, long expectedSize, String expectedSha256)
            throws IOException {
        requireTransaction();
        if (expectedSize < 0 || expectedSha256 == null || !expectedSha256.matches("[0-9a-fA-F]{64}")) {
            throw integrityFailure();
        }
        Path source = location(tenantId, sourceName);
        write(tenantId, destinationName, () -> Files.newInputStream(source),
                new ExpectedContent(expectedSize, expectedSha256));
    }

    private static void copyBounded(InputStream input, Path destination, long maximum) throws IOException {
        try (var output = Files.newOutputStream(destination)) {
            byte[] buffer = new byte[8192];
            long copied = 0;
            int count;
            while ((count = input.read(buffer)) >= 0) {
                if (count == 0) continue;
                if (count > maximum - copied) throw integrityFailure();
                output.write(buffer, 0, count);
                copied += count;
            }
        }
    }

    private static IOException integrityFailure() {
        LOG.warn("FILE_SOURCE_INTEGRITY_FAILED; isolated reconciliation required");
        return new IOException("Source integrity check failed");
    }

    private record ExpectedContent(long size, String sha256) { }

    private Path location(UUID tenantId, String storageName) throws IOException {
        Path tenant = root.resolve(tenantId.toString());
        Path path = tenant.resolve(storageName).normalize();
        if (!tenant.equals(path.getParent())) throw new IOException("Invalid storage object name");
        return path;
    }

    private static void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("File writes require an active database transaction");
        }
    }

    private static String sha256(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) >= 0) {
                if (count > 0) digest.update(buffer, 0, count);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static void cleanup(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException | SecurityException exception) {
            // Never include file names, source content or credentials in diagnostics.
            LOG.warn("FILE_BLOB_CLEANUP_FAILED; isolated reconciliation required");
        }
    }
}
