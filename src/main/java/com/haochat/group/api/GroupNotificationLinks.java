package com.haochat.group.api;

import com.haochat.identity.AuthPrincipal;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Returns only current membership-scoped routing metadata, never message bodies. */
public interface GroupNotificationLinks {
    Map<UUID, Link> visibleLinks(AuthPrincipal actor, Set<UUID> messageIds);

    record Link(UUID groupId, boolean allowOriginalPreview) { }
}
