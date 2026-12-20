package com.haochat.file;

import com.haochat.file.api.ExternalOfficeAdapter;
import com.haochat.file.api.SecureFileAccess;
import com.haochat.identity.AuthPrincipal;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@ConditionalOnProperty(name="haochat.documents.office-adapter",havingValue="disabled",matchIfMissing=true)
public class DisabledExternalOfficeAdapter implements ExternalOfficeAdapter {
    public String adapterName(){return "disabled";} public boolean available(){return false;}
    public String unavailableReason(){return "外部 Office 适配器未配置";}
    public OfficeSession createSession(AuthPrincipal actor, UUID fileId, int version, Set<SecureFileAccess.Permission> permissions,String callbackReference,String requestId){throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"DOCUMENT_OFFICE_UNAVAILABLE: "+unavailableReason());}
}
