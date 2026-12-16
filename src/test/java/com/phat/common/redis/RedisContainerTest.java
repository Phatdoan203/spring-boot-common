package com.phat.common.redis;

import com.phat.common.properties.RedisCacheProperties;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class RedisContainerTest {
    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Test
    void writesExpiringJsonAndEvictsOnlyTheSelectedNamespace() {
        var factory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        factory.afterPropertiesSet();
        try {
            var template = new StringRedisTemplate(factory);
            var first = new RedisCacheService(template,
                    new RedisCacheProperties("first", Duration.ofMinutes(1), Map.of()));
            var second = new RedisCacheService(template,
                    new RedisCacheProperties("second", Duration.ofMinutes(1), Map.of()));
            first.put("items", "42", "one");
            second.put("items", "42", "two");
            long ttl = template.getExpire("first:items:42", TimeUnit.MILLISECONDS);
            assertTrue(ttl > 0 && ttl <= 60000);
            assertEquals("one", first.getOrLoad("items", "42", String.class, () -> fail("miss")));
            first.evict("items", "42");
            assertTrue(first.get("items", "42", String.class).isEmpty());
            assertEquals("two", second.get("items", "42", String.class).orElseThrow());
        } finally {
            factory.destroy();
        }
    }
}
