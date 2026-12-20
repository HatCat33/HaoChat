package com.haochat.notification;

import java.util.Optional;
import java.util.UUID;

public interface NotificationPreferenceRepository {
    Optional<NotificationPreferenceService.StoredPreference> find(UUID tenantId, UUID userId);
    void save(UUID tenantId, UUID userId, NotificationPreferenceService.StoredPreference preference);
}
