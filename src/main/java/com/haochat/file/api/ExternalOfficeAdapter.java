package com.haochat.file.api;

import com.haochat.identity.AuthPrincipal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public interface ExternalOfficeAdapter {
    String adapterName();
    boolean available();
    String unavailableReason();
    OfficeSession createSession(AuthPrincipal actor, UUID fileId, int version, Set<SecureFileAccess.Permission> permissions,
            String callbackReference, String requestId);
    record OfficeSession(String adapterName,String sessionReference,String editorUrl,Instant expiresAt){}
}
