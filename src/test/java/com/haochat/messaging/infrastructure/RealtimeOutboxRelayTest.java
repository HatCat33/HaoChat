package com.haochat.messaging.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.never;
import org.mockito.ArgumentCaptor;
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
    void ownerFitsDatabaseColumnWithoutSplittingUnicode() {
        String prefix = "节点".repeat(65);
        String first = RealtimeOutboxRelay.batchOwner(prefix);
        assertThat(first).hasSize(120).startsWith("节点").isNotEqualTo(RealtimeOutboxRelay.batchOwner(prefix));
    }

    @Test
    void lostOwnershipAndWriteErrorsNeverCountAsPublicationAndBatchContinues() {
        var store = org.mockito.Mockito.mock(RealtimeOutboxStore.class);
        var redis = org.mockito.Mockito.mock(StringRedisTemplate.class);
        var mapper = JsonMapper.builder().findAndAddModules().build();
        var events = java.util.stream.IntStream.range(0, 4).mapToObj(i ->
                new RealtimeOutboxStore.ClaimedEvent(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                        "message.created", 1, mapper.valueToTree(Map.of("index", i)), Instant.now(), 0)).toList();
        when(store.claim(any(), eq(10), any())).thenReturn(events);
        when(redis.convertAndSend(eq("channel"), any(String.class))).thenReturn(1L, 1L, 0L, 1L);
        when(store.markPublished(any(), any())).thenReturn(false)
                .thenThrow(new IllegalStateException()).thenReturn(true);
        when(store.reschedule(any(), any(), any(), any())).thenThrow(new IllegalStateException());
        var meters = new SimpleMeterRegistry();
        var relay = new RealtimeOutboxRelay(store, redis, mapper, "channel", "node", 10,
                Duration.ofSeconds(30), meters);
        relay.relay();
        verify(store, never()).reschedule(eq(events.get(1).id()), any(), any(), any());
        verify(store).markPublished(eq(events.getLast().id()), any());
        assertThat(meters.counter("haochat.realtime.outbox.failed").count()).isEqualTo(1);
        assertThat(meters.counter("haochat.realtime.outbox.lease.lost").count()).isEqualTo(1);
        assertThat(meters.counter("haochat.realtime.outbox.write.failed").count()).isEqualTo(2);
        assertThat(meters.counter("haochat.realtime.outbox.published").count()).isEqualTo(1);
    }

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
        when(store.claim(startsWith("instance-a/"), eq(10), any())).thenReturn(List.of(event), List.of(event));
        when(store.reschedule(eq(eventId), any(), any(), any())).thenReturn(true);
        when(store.markPublished(eq(eventId), any())).thenReturn(true);
        when(redis.convertAndSend(eq("channel"), any(String.class)))
                .thenThrow(new RedisConnectionFailureException("down")).thenReturn(1L);
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        RealtimeOutboxRelay relay = new RealtimeOutboxRelay(store, redis,
                JsonMapper.builder().findAndAddModules().build(), "channel", "instance-a", 10,
                Duration.ofSeconds(30), meters);

        relay.relay();
        relay.relay();

        var owners = ArgumentCaptor.forClass(String.class);
        verify(store, org.mockito.Mockito.times(2)).claim(owners.capture(), eq(10), any());
        assertThat(owners.getAllValues()).doesNotHaveDuplicates();
        verify(store).reschedule(eq(eventId), eq(owners.getAllValues().getFirst()), eq("REDIS_REDISCONNECTIONFAILUREEXCEPTION"),
                any(Instant.class));
        verify(store).markPublished(eventId, owners.getAllValues().getLast());
        assertThat(meters.counter("haochat.realtime.outbox.failed").count()).isEqualTo(1);
        assertThat(meters.counter("haochat.realtime.outbox.published").count()).isEqualTo(1);
    }
}
