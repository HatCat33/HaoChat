package com.haochat.system.operations.infrastructure;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import javax.sql.DataSource;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Component;

@Component
public final class DependencyMetrics {
    public DependencyMetrics(DataSource dataSource, RedisConnectionFactory redis, MeterRegistry registry) {
        Gauge.builder("haochat.dependency.up", dataSource, DependencyMetrics::databaseUp)
                .tag("dependency", "postgresql").description("Required dependency reachability").register(registry);
        Gauge.builder("haochat.dependency.up", redis, DependencyMetrics::redisUp)
                .tag("dependency", "redis").description("Required dependency reachability").register(registry);
    }

    private static double databaseUp(DataSource dataSource) {
        try (var connection = dataSource.getConnection()) {
            return connection.isValid(2) ? 1 : 0;
        } catch (Exception failure) {
            return 0;
        }
    }

    private static double redisUp(RedisConnectionFactory factory) {
        try (var connection = factory.getConnection()) {
            return connection.ping() != null ? 1 : 0;
        } catch (Exception failure) {
            return 0;
        }
    }
}
