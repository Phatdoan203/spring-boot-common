package com.phat.common.redis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.phat.common.properties.RedisCacheProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import com.phat.common.transaction.TransactionCallbacks;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

public final class RedisCacheService implements CacheService {
    private static final Logger log = LoggerFactory.getLogger(RedisCacheService.class);
    private final ObjectMapper json;
    private final StringRedisTemplate redis;
    private final RedisCacheProperties properties;

    /** Uses a standalone mapper with Java time support. Prefer the three-argument form inside Spring Boot. */
    public RedisCacheService(StringRedisTemplate redis, RedisCacheProperties properties) {
        this(redis, properties, JsonMapper.builder().addModule(new JavaTimeModule()).build());
    }

    /** Uses the application's mapper so cached DTOs follow the same Jackson settings as the API. */
    public RedisCacheService(StringRedisTemplate redis, RedisCacheProperties properties, ObjectMapper json) {
        this.json = Objects.requireNonNull(json);
        this.redis = redis;
        this.properties = properties;
    }

    @Override
    public <T> Optional<T> get(String region, String key, Class<T> type) {
        String redisKey = properties.redisKey(region, key);
        if (inWriteTransaction()) return Optional.empty();
        try {
            String value = redis.opsForValue().get(redisKey);
            return value == null ? Optional.empty() : Optional.ofNullable(json.readValue(value, type));
        } catch (DataAccessException | JsonProcessingException failure) {
            log.warn("Cache read failed for region {} ({})", region, failure.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    @Override
    public <T> T getOrLoad(String region, String key, Class<T> type, Supplier<T> loader) {
        if (inWriteTransaction()) return loader.get();
        return get(region, key, type).orElseGet(() -> {
            T result = loader.get();
            if (result != null) put(region, key, result);
            return result;
        });
    }

    @Override
    public void put(String region, String key, Object value) {
        String redisKey = properties.redisKey(region, key);
        if (value == null) return;
        try {
            String snapshot = json.writeValueAsString(value);
            afterCommit(region, () -> redis.opsForValue().set(redisKey, snapshot, properties.ttlFor(region)));
        } catch (JsonProcessingException failure) {
            log.warn("Cache serialization failed for region {}", region);
        }
    }

    @Override
    public void evict(String region, String key) {
        String redisKey = properties.redisKey(region, key);
        afterCommit(region, () -> redis.delete(redisKey));
    }

    private static boolean inWriteTransaction() {
        return TransactionSynchronizationManager.isActualTransactionActive()
                && !TransactionSynchronizationManager.isCurrentTransactionReadOnly();
    }

    private static void afterCommit(String region, Runnable operation) {
        Runnable bestEffort = () -> {
            try {
                operation.run();
            } catch (DataAccessException failure) {
                log.warn("Cache mutation failed for region {} ({})", region, failure.getClass().getSimpleName());
            }
        };
        if (!TransactionCallbacks.afterCommitOrNow(bestEffort)) {
            log.warn("Skipping cache mutation without transaction synchronization for region {}", region);
        }
    }
}
