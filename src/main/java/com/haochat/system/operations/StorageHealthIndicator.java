package com.haochat.system.operations;

import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("haochatStorage")
public final class StorageHealthIndicator implements HealthIndicator {
    private final Path storage;
    private final long minimumFreeBytes;

    public StorageHealthIndicator(@Value("${haochat.files.storage-path}") String storagePath,
            @Value("${HAOCHAT_MIN_FREE_BYTES:1073741824}") long minimumFreeBytes) {
        this.storage = Path.of(storagePath).toAbsolutePath().normalize();
        this.minimumFreeBytes = minimumFreeBytes;
    }

    @Override
    public Health health() {
        try {
            long free = Files.getFileStore(storage).getUsableSpace();
            return Files.isWritable(storage) && free >= minimumFreeBytes
                    ? Health.up().withDetail("headroom", "sufficient").build()
                    : Health.down().withDetail("reason", "storage_unwritable_or_low_headroom").build();
        } catch (Exception failure) {
            return Health.down().withDetail("reason", "storage_unavailable").build();
        }
    }
}
