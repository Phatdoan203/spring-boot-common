package com.phat.common.redis;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

import com.phat.common.properties.RedisCacheProperties;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import javax.sql.DataSource;
import java.sql.Connection;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RedisCacheServiceTest {
    static final class View {
        private final long id;
        private final String name;

        @JsonCreator
        View(
            @JsonProperty("id") long id,
            @JsonProperty("name") String name) {
            this.id = id;
            this.name = name;
        }

        public long getId() {
            return id;
        }

        long id() {
            return id;
        }

        public String getName() {
            return name;
        }

        String name() {
            return name;
        }

        @Override
        public boolean equals(Object value) {
            return value instanceof View other
                    && id == other.id
                    && Objects.equals(name, other.name);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, name);
        }
    }

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class,
            withSettings().mockMaker(MockMakers.PROXY));
    private final StringRedisTemplate redis = new StringRedisTemplate() {
        @Override public ValueOperations<String, String> opsForValue() { return values; }
        @Override public Boolean delete(String key) { deleted = key; return true; }
    };
    private String deleted;
    private final CacheService cache = new RedisCacheService(redis,
            new RedisCacheProperties("lab", Duration.ofMinutes(5), Map.of("items", Duration.ofSeconds(15))));

    @Test
    void missThenHitUsesTypedJsonAndPerCacheTtl() {
        var calls = new AtomicInteger();
        var view = new View(7, "example");
        when(values.get("lab:items:7")).thenReturn(null, "{\"id\":7,\"name\":\"example\"}");
        for (int i = 0; i < 2; i++) {
            assertEquals(view, cache.getOrLoad("items", "7", View.class, () -> {
                calls.incrementAndGet();
                return view;
            }));
        }
        assertEquals(1, calls.get());
        verify(values).set("lab:items:7", "{\"id\":7,\"name\":\"example\"}", Duration.ofSeconds(15));
        cache.put("other", "7", view);
        verify(values).set(eq("lab:other:7"), anyString(), eq(Duration.ofMinutes(5)));
    }

    @Test
    void usesApplicationMapperSettings() {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .enable(com.fasterxml.jackson.databind.SerializationFeature.INDENT_OUTPUT);
        var appCache = new RedisCacheService(redis,
                new RedisCacheProperties("lab", Duration.ofMinutes(5), Map.of()), mapper);
        appCache.put("items", "7", new View(7, "example"));
        verify(values).set(eq("lab:items:7"), argThat(json -> json.contains("\n")), eq(Duration.ofMinutes(5)));
    }

    @Test
    void redisFailureOrBadJsonFallsBackButBusinessExceptionIsPreserved() {
        when(values.get("lab:items:7")).thenReturn("invalid json")
                .thenThrow(new RedisConnectionFailureException("offline"));
        var expected = new View(7, "ok");
        assertSame(expected, cache.getOrLoad("items", "7", View.class, () -> expected));
        assertSame(expected, cache.getOrLoad("items", "7", View.class, () -> expected));
        var failure = new IllegalStateException("business failure");
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> cache.getOrLoad("items", "7", View.class, () -> { throw failure; })));
    }

    @Test
    void skipsNullAndRejectsAmbiguousRegionsOrInvalidTtl() {
        assertNull(cache.getOrLoad("items", "7", View.class, () -> null));
        verify(values, never()).set(anyString(), anyString(), any(Duration.class));
        assertThrows(IllegalArgumentException.class, () -> cache.evict("items:other", "7"));
        assertThrows(IllegalArgumentException.class, () -> new RedisCacheProperties("lab", Duration.ZERO, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new RedisCacheProperties("lab", Duration.ofSeconds(1),
                Map.of("items", Duration.ofNanos(1))));
    }

    @Test
    void springRollbackDiscardsBothEvictionAndWrite() throws Exception {
        var ds = mock(DataSource.class, withSettings().mockMaker(MockMakers.PROXY));
        var connection = mock(Connection.class, withSettings().mockMaker(MockMakers.PROXY));
        when(ds.getConnection()).thenReturn(connection);
        var transaction = new TransactionTemplate(new DataSourceTransactionManager(ds));
        transaction.executeWithoutResult(status -> {
            cache.evict("items", "7");
            cache.put("items", "8", "pending");
            status.setRollbackOnly();
        });
        verify(connection).rollback();
        assertNull(deleted);
        verifyNoInteractions(values);
    }

    @Test
    void writeTransactionBypassesReadsAndDefersEvictionUntilCommit() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            var expected = new View(7, "pending");
            assertSame(expected, cache.getOrLoad("items", "7", View.class, () -> expected));
            verifyNoInteractions(values);
            cache.evict("items", "7");
            assertNull(deleted);
            var callbacks = TransactionSynchronizationManager.getSynchronizations();
            assertEquals(1, callbacks.size());
            callbacks.getFirst().afterCommit();
            assertEquals("lab:items:7", deleted);
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }
}
