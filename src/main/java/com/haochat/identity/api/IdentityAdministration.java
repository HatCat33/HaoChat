package com.haochat.identity.api;

import java.util.UUID;

/** Controlled identity mutations requested by other bounded contexts. */
public interface IdentityAdministration {
    UUID provisionBotIdentity(UUID tenantId, UUID requestedUserId, String username, String displayName);

    void updateOrganizationProfile(UUID tenantId, UUID userId, String employeeNo, String phone, String email,
            UUID managerUserId);

    void updateMemberClassification(UUID tenantId, UUID userId, String memberType, String externalOrganization);

    boolean changeTenantStatus(UUID tenantId, String status);

    /** Stable trust projection for high-risk governance entry points; never exposes device identifiers. */
    boolean isTrustedNormalDevice(UUID tenantId, UUID userId, UUID deviceId);
}
