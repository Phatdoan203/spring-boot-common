package com.phat.common.redis;

import java.util.Optional;
import java.util.function.Supplier;

public interface CacheService {
    <T> Optional<T> get(String region, String key, Class<T> type);
    <T> T getOrLoad(String region, String key, Class<T> type, Supplier<T> loader);
    void put(String region, String key, Object value);
    void evict(String region, String key);
}
