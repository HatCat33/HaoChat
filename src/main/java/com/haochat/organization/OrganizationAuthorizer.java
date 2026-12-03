package com.haochat.organization;

import com.haochat.identity.AuthPrincipal;
import java.util.UUID;

/** Stable authorization port owned by the organization module. */
public abstract class OrganizationAuthorizer {
    public abstract void requireTenantAdministrator(AuthPrincipal principal);
    public abstract void require(AuthPrincipal principal, String permission, UUID departmentId);
    public abstract void require(AuthPrincipal principal, String permission, UUID departmentId, UUID targetUserId);
    public abstract boolean can(AuthPrincipal principal, String permission, UUID departmentId);
    public abstract boolean can(AuthPrincipal principal, String permission, UUID departmentId, UUID targetUserId);
}
