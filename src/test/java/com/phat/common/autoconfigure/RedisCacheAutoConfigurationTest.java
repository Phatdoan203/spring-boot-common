package com.phat.common.autoconfigure;

import com.phat.common.autoconfigure.configuration.CommonRedisCacheAutoConfiguration;
import com.phat.common.properties.RedisCacheProperties;
import com.phat.common.redis.CacheService;
import com.phat.common.redis.RedisCacheService;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RedisCacheAutoConfigurationTest {
    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration(CommonRedisCacheAutoConfiguration.class)
    static class Consumer {}

    private AnnotationConfigApplicationContext context(boolean template, Map<String, Object> settings) {
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", settings));
        if (template) context.getBeanFactory().registerSingleton("redis", new StringRedisTemplate());
        context.register(Consumer.class);
        return context;
    }

    @Test
    void needsExplicitOptInAndRedisTemplate() {
        try (var disabled = context(true, Map.of());
             var missing = context(false, Map.of("common.cache.redis.enabled", "true"))) {
            for (var ctx : new AnnotationConfigApplicationContext[]{disabled, missing}) {
                ctx.refresh();
                assertTrue(ctx.getBeansOfType(CacheService.class).isEmpty());
            }
        }
    }

    @Test
    void bindsDefaultsAndRegionTtl() {
        try (var ctx = context(true, Map.of("common.cache.redis.enabled", "true",
                "common.cache.redis.namespace", "test", "common.cache.redis.ttls.items", "15s"))) {
            ctx.refresh();
            assertInstanceOf(RedisCacheService.class, ctx.getBean(CacheService.class));
            var properties = ctx.getBean(RedisCacheProperties.class);
            assertEquals(Duration.ofMinutes(5), properties.ttlFor("other"));
            assertEquals(Duration.ofSeconds(15), properties.ttlFor("items"));
        }
    }

    @Test
    void userCacheWinsWithoutRequiringRedisSettings() {
        try (var ctx = context(true, Map.of("common.cache.redis.enabled", "true"))) {
            var cache = mock(CacheService.class, withSettings().mockMaker(MockMakers.PROXY));
            ctx.getBeanFactory().registerSingleton("userCache", cache);
            ctx.refresh();
            assertSame(cache, ctx.getBean(CacheService.class));
        }
    }
}
