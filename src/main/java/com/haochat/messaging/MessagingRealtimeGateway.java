package com.haochat.messaging;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.UserAccessRevokedEvent;
import com.haochat.messaging.api.LocalRealtimeDelivery;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class MessagingRealtimeGateway extends TextWebSocketHandler implements LocalRealtimeDelivery {

    private static final Logger LOGGER = LoggerFactory.getLogger(MessagingRealtimeGateway.class);

    public static final String PRINCIPAL_ATTRIBUTE = MessagingRealtimeGateway.class.getName() + ".principal";

    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<UUID, Set<WebSocketSession>> sessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Instant> deliveredEventIds = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<UUID> deliveredEventOrder = new ConcurrentLinkedQueue<>();

    public MessagingRealtimeGateway(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        AuthPrincipal principal = principal(session);
        if (principal == null) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        sessions.computeIfAbsent(principal.userId(), ignored -> ConcurrentHashMap.newKeySet()).add(session);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        if ("ping".equals(message.getPayload())) {
            session.sendMessage(new TextMessage("{\"type\":\"pong\"}"));
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void userAccessRevoked(UserAccessRevokedEvent event) {
        disconnect(event.userId(), event.deviceId(), event.sessionId(), CloseStatus.POLICY_VIOLATION);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        AuthPrincipal principal = principal(session);
        if (principal == null) return;
        Set<WebSocketSession> userSessions = sessions.get(principal.userId());
        if (userSessions != null) {
            userSessions.remove(session);
            if (userSessions.isEmpty()) {
                sessions.remove(principal.userId(), userSessions);
            }
        }
    }

    @Override
    public void deliver(UUID eventId, UUID tenantId, UUID userId, String type, JsonNode payload) {
        if (eventId == null || tenantId == null || userId == null) return;
        Set<WebSocketSession> userSessions = sessions.getOrDefault(userId, Set.of());
        if (userSessions.isEmpty() || alreadyDelivered(eventId)) return;
        String body;
        try {
            body = objectMapper.writeValueAsString(new RealtimeEvent(type, payload));
        } catch (RuntimeException exception) {
            LOGGER.error("Realtime event serialization failed type={} error={}", safeType(type),
                    exception.getClass().getSimpleName());
            return;
        }
        for (WebSocketSession session : userSessions) {
            AuthPrincipal principal = principal(session);
            if (principal == null || !tenantId.equals(principal.tenantId()) || !userId.equals(principal.userId())) {
                continue;
            }
            if (!session.isOpen()) {
                userSessions.remove(session);
                continue;
            }
            try {
                synchronized (session) {
                    session.sendMessage(new TextMessage(body));
                }
            } catch (IOException exception) {
                userSessions.remove(session);
                LOGGER.warn("Realtime connection send failed userId={} sessionId={} error={}", userId,
                        session.getId(), exception.getClass().getSimpleName());
                try {
                    session.close(CloseStatus.SERVER_ERROR);
                } catch (IOException ignored) { }
            }
        }
        if (userSessions.isEmpty()) sessions.remove(userId, userSessions);
    }

    private boolean alreadyDelivered(UUID eventId) {
        Instant now = Instant.now();
        if (deliveredEventIds.putIfAbsent(eventId, now) != null) return true;
        deliveredEventOrder.add(eventId);
        Instant cutoff = now.minus(Duration.ofMinutes(10));
        while (deliveredEventIds.size() > 10_000) {
            UUID oldest = deliveredEventOrder.poll();
            if (oldest == null) break;
            Instant recordedAt = deliveredEventIds.get(oldest);
            if (recordedAt != null && (recordedAt.isBefore(cutoff) || deliveredEventIds.size() > 10_000)) {
                deliveredEventIds.remove(oldest, recordedAt);
            }
        }
        return false;
    }

    private void disconnect(UUID userId, UUID deviceId, UUID sessionId, CloseStatus status) {
        Set<WebSocketSession> userSessions = sessions.get(userId);
        if (userSessions == null) {
            return;
        }
        for (WebSocketSession session : Set.copyOf(userSessions)) {
            AuthPrincipal principal = principal(session);
            if (principal == null) {
                userSessions.remove(session);
                continue;
            }
            if (deviceId != null && !deviceId.equals(principal.deviceId())) continue;
            if (sessionId != null && !sessionId.equals(principal.sessionId())) continue;
            if (!session.isOpen()) {
                continue;
            }
            try {
                session.close(status);
            } catch (IOException ignored) { }
        }
        if (deviceId == null) sessions.remove(userId);
    }

    private AuthPrincipal principal(WebSocketSession session) {
        return (AuthPrincipal) session.getAttributes().get(PRINCIPAL_ATTRIBUTE);
    }

    private String safeType(String type) {
        return type != null && type.matches("[a-zA-Z0-9._-]{1,80}") ? type : "invalid";
    }

    private record RealtimeEvent(String type, Object payload) { }
}
