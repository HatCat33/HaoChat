package com.haochat.messaging.infrastructure;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;

import com.haochat.messaging.api.LocalRealtimeDelivery;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.DefaultMessage;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class RealtimeRedisSubscriberTest {

    private final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    private final LocalRealtimeDelivery delivery = org.mockito.Mockito.mock(LocalRealtimeDelivery.class);
    private final RealtimeRedisSubscriber subscriber = new RealtimeRedisSubscriber(mapper, delivery);

    @Test
    void validEnvelopeIsDeliveredAndUnknownTypeIsRejected() {
        UUID eventId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        RealtimeEnvelope valid = new RealtimeEnvelope(eventId, tenantId, userId, "message.created", 1,
                Instant.now(), mapper.valueToTree(Map.of("messageId", "one")));
        subscriber.onMessage(message(valid), null);
        verify(delivery).deliver(eventId, tenantId, userId, "message.created", valid.payload());

        RealtimeEnvelope unknown = new RealtimeEnvelope(UUID.randomUUID(), tenantId, userId, "unsafe.type", 1,
                Instant.now(), mapper.valueToTree(Map.of("messageId", "two")));
        subscriber.onMessage(message(unknown), null);
        verify(delivery, never()).deliver(unknown.eventId(), tenantId, userId, "unsafe.type", unknown.payload());
    }

    @Test
    void sameBroadcastCanReachTwoApplicationInstances() {
        LocalRealtimeDelivery secondDelivery = org.mockito.Mockito.mock(LocalRealtimeDelivery.class);
        RealtimeRedisSubscriber secondSubscriber = new RealtimeRedisSubscriber(mapper, secondDelivery);
        RealtimeEnvelope event = new RealtimeEnvelope(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                "group.message.created", 1, Instant.now(), mapper.valueToTree(Map.of("messageId", "shared")));

        subscriber.onMessage(message(event), null);
        secondSubscriber.onMessage(message(event), null);

        verify(delivery).deliver(event.eventId(), event.tenantId(), event.targetUserId(), event.type(), event.payload());
        verify(secondDelivery).deliver(event.eventId(), event.tenantId(), event.targetUserId(), event.type(),
                event.payload());
    }

    private DefaultMessage message(RealtimeEnvelope envelope) {
        return new DefaultMessage("haochat:realtime:v1".getBytes(StandardCharsets.UTF_8),
                mapper.writeValueAsBytes(envelope));
    }
}
