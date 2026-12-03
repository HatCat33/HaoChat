package com.haochat.messaging;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

class MessagingRealtimeGatewayTest {

    @Test
    void connectionWithoutAuthenticatedPrincipalIsClosed() throws Exception {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getAttributes()).thenReturn(new HashMap<>());

        new MessagingRealtimeGateway(JsonMapper.builder().build()).afterConnectionEstablished(session);

        verify(session).close(CloseStatus.POLICY_VIOLATION);
    }
}
