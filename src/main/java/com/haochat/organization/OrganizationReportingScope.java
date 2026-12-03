package com.haochat.organization;

import java.util.List;
import java.util.UUID;

/** Public organization scope contract for reporting modules. */
public interface OrganizationReportingScope {
    List<UUID> activeUserIds(UUID tenantId);

    boolean activeUserExists(UUID tenantId, UUID userId);

    boolean activeDepartmentExists(UUID tenantId, UUID departmentId);

    List<UUID> activeUserIdsIncludingDepartmentDescendants(UUID tenantId, UUID departmentId);
}
