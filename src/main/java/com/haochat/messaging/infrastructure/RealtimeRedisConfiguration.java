package com.haochat.messaging.infrastructure;

import com.haochat.messaging.api.LocalRealtimeDelivery;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.util.backoff.ExponentialBackOff;
import tools.jackson.databind.ObjectMapper;

@Configuration
@ConditionalOnProperty(prefix = "haochat.realtime", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RealtimeRedisConfiguration {

    @Bean
    RealtimeRedisSubscriber realtimeRedisSubscriber(ObjectMapper objectMapper,
            LocalRealtimeDelivery localRealtimeDelivery) {
        return new RealtimeRedisSubscriber(objectMapper, localRealtimeDelivery);
    }

    @Bean
    RedisMessageListenerContainer realtimeRedisListenerContainer(RedisConnectionFactory connectionFactory,
            RealtimeRedisSubscriber subscriber,
            @Value("${haochat.realtime.channel:haochat:realtime:v1}") String channel) {
        RedisMessageListenerContainer container = new ResilientRedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.setRecoveryBackoff(new ExponentialBackOff(1_000L, 2.0));
        container.setMaxSubscriptionRegistrationWaitingTime(1_000L);
        container.addMessageListener(subscriber, new ChannelTopic(channel));
        return container;
    }
}
