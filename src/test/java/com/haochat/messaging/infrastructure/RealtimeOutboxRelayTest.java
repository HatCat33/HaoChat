package com.haochat.messaging.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

class RealtimeOutboxRelayTest {

    @Test
    void exponentialBackoffIsBounded() {
        assertThat(RealtimeOutboxRelay.backoff(1)).isEqualTo(Duration.ofSeconds(1));
        assertThat(RealtimeOutboxRelay.backoff(4)).isEqualTo(Duration.ofSeconds(8));
        assertThat(RealtimeOutboxRelay.backoff(100)).isEqualTo(Duration.ofSeconds(256));
    }

    @Test
    void redisFailureReschedulesAndLaterSuccessPublishes() {
        RealtimeOutboxStore store = org.mockito.Mockito.mock(RealtimeOutboxStore.class);
        StringRedisTemplate redis = org.mockito.Mockito.mock(StringRedisTemplate.class);
        UUID eventId = UUID.randomUUID();
        RealtimeOutboxStore.ClaimedEvent event = new RealtimeOutboxStore.ClaimedEvent(eventId, UUID.randomUUID(),
                UUID.randomUUID(), "message.created", 1,
                JsonMapper.builder().findAndAddModules().build().valueToTree(Map.of("messageId", "one")),
                Instant.now(), 0);
        when(store.claim(eq("instance-a"), eq(10), any())).thenReturn(List.of(event), List.of(event));
        when(redis.convertAndSend(eq("channel"), any(String.class)))
                .thenThrow(new RedisConnectionFailureException("down")).thenReturn(1L);
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        RealtimeOutboxRelay relay = new RealtimeOutboxRelay(store, redis,
                JsonMapper.builder().findAndAddModules().build(), "channel", "instance-a", 10,
                Duration.ofSeconds(30), meters);

        relay.relay();
        relay.relay();

        verify(store).reschedule(eq(eventId), eq("instance-a"), eq("REDIS_REDISCONNECTIONFAILUREEXCEPTION"),
                any(Instant.class));
        verify(store).markPublished(eventId, "instance-a");
        assertThat(meters.counter("haochat.realtime.outbox.failed").count()).isEqualTo(1);
        assertThat(meters.counter("haochat.realtime.outbox.published").count()).isEqualTo(1);
    }
}
