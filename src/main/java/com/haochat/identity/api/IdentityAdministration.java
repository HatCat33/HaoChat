package com.haochat.identity.api;

import java.util.UUID;

/** Controlled identity mutations requested by other bounded contexts. */
public interface IdentityAdministration {
    void updateOrganizationProfile(UUID tenantId, UUID userId, String employeeNo, String phone, String email,
            UUID managerUserId);

    boolean changeTenantStatus(UUID tenantId, String status);
}
