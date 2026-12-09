package com.haochat.messaging;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.haochat.identity.AuthPrincipal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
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

    @Test
    void duplicateEventIsDeliveredOnceAndTenantMismatchIsRejected() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        WebSocketSession session = session(tenantId, userId, "session-a");
        MessagingRealtimeGateway gateway = new MessagingRealtimeGateway(JsonMapper.builder().build());
        gateway.afterConnectionEstablished(session);
        UUID eventId = UUID.randomUUID();

        gateway.deliver(eventId, tenantId, userId, "message.created",
                JsonMapper.builder().build().valueToTree(Map.of("messageId", "one")));
        gateway.deliver(eventId, tenantId, userId, "message.created",
                JsonMapper.builder().build().valueToTree(Map.of("messageId", "one")));
        gateway.deliver(UUID.randomUUID(), UUID.randomUUID(), userId, "message.created",
                JsonMapper.builder().build().valueToTree(Map.of("messageId", "other-tenant")));

        verify(session, times(1)).sendMessage(org.mockito.ArgumentMatchers.any(TextMessage.class));
    }

    @Test
    void oneBrokenConnectionDoesNotBlockAnotherConnection() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        WebSocketSession broken = session(tenantId, userId, "broken");
        WebSocketSession healthy = session(tenantId, userId, "healthy");
        org.mockito.Mockito.doThrow(new java.io.IOException("broken"))
                .when(broken).sendMessage(org.mockito.ArgumentMatchers.any(TextMessage.class));
        MessagingRealtimeGateway gateway = new MessagingRealtimeGateway(JsonMapper.builder().build());
        gateway.afterConnectionEstablished(broken);
        gateway.afterConnectionEstablished(healthy);

        gateway.deliver(UUID.randomUUID(), tenantId, userId, "message.created",
                JsonMapper.builder().build().valueToTree(Map.of("messageId", "one")));

        verify(healthy).sendMessage(org.mockito.ArgumentMatchers.any(TextMessage.class));
        verify(broken).close(CloseStatus.SERVER_ERROR);
    }

    private WebSocketSession session(UUID tenantId, UUID userId, String id) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        when(session.getAttributes()).thenReturn(new HashMap<>(Map.of(
                MessagingRealtimeGateway.PRINCIPAL_ATTRIBUTE,
                new AuthPrincipal(tenantId, userId, "user", "用户", "MEMBER"))));
        return session;
    }
}
