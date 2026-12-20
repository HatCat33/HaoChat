package com.haochat.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class DisabledExternalOfficeAdapterTest {
    @Test void failsClosedWithoutPretendingEditorExists(){
        var adapter=new DisabledExternalOfficeAdapter();
        var actor=new AuthPrincipal(UUID.randomUUID(),UUID.randomUUID(),"member","成员","MEMBER");
        ResponseStatusException failure=assertThrows(ResponseStatusException.class,()->adapter.createSession(actor,UUID.randomUUID(),1,Set.of(Permission.EDIT_CONTENT),"callback","request"));
        assertThat(failure.getStatusCode().value()).isEqualTo(503);assertThat(adapter.available()).isFalse();assertThat(adapter.adapterName()).isEqualTo("disabled");
    }
}
