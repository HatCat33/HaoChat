package com.haochat.messaging.infrastructure;

import com.haochat.messaging.api.LocalRealtimeDelivery;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import tools.jackson.databind.ObjectMapper;

public class RealtimeRedisSubscriber implements MessageListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(RealtimeRedisSubscriber.class);
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "message.created", "message.updated", "message.recalled", "conversation.read",
            "group.message.created", "group.message.updated", "group.message.recalled",
            "group.membership.added", "group.membership.removed", "group.membership.changed",
            "group.dissolved", "notification.created");

    private final ObjectMapper objectMapper;
    private final LocalRealtimeDelivery localDelivery;

    public RealtimeRedisSubscriber(ObjectMapper objectMapper, LocalRealtimeDelivery localDelivery) {
        this.objectMapper = objectMapper;
        this.localDelivery = localDelivery;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            RealtimeEnvelope envelope = objectMapper.readValue(
                    new String(message.getBody(), StandardCharsets.UTF_8), RealtimeEnvelope.class);
            if (!valid(envelope)) {
                LOGGER.warn("Rejected invalid realtime broadcast");
                return;
            }
            localDelivery.deliver(envelope.eventId(), envelope.tenantId(), envelope.targetUserId(),
                    envelope.type(), envelope.payload());
        } catch (Exception exception) {
            LOGGER.warn("Rejected unreadable realtime broadcast error={}", exception.getClass().getSimpleName());
        }
    }

    private boolean valid(RealtimeEnvelope event) {
        return event != null && event.eventId() != null && event.tenantId() != null
                && event.targetUserId() != null && event.version() == 1
                && ALLOWED_TYPES.contains(event.type()) && event.payload() != null;
    }
}
