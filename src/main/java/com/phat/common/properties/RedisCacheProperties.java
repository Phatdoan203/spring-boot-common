package com.phat.common.properties;

import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.Map;
import java.util.regex.Pattern;

@ConfigurationProperties("common.cache.redis")
public final class RedisCacheProperties {
    private final String namespace;
    private final Duration ttl;
    private final Map<String, Duration> ttls;

    public RedisCacheProperties(String namespace, @DefaultValue("5m") Duration ttl, Map<String, Duration> ttls) {
        validateSegment(namespace);
        validateTtl(ttl);
        ttls = ttls == null ? Map.of() : Map.copyOf(ttls);
        ttls.forEach((region, duration) -> {
            validateSegment(region);
            validateTtl(duration);
        });
        this.namespace = namespace;
        this.ttl = ttl;
        this.ttls = ttls;
    }

    public String getNamespace() {
        return namespace;
    }

    public String namespace() {
        return namespace;
    }

    public Duration getTtl() {
        return ttl;
    }

    public Duration ttl() {
        return ttl;
    }

    public Map<String, Duration> getTtls() {
        return ttls;
    }

    public Map<String, Duration> ttls() {
        return ttls;
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof RedisCacheProperties other
                && Objects.equals(namespace, other.namespace)
                && Objects.equals(ttl, other.ttl)
                && Objects.equals(ttls, other.ttls);
    }

    @Override
    public int hashCode() {
        return Objects.hash(namespace, ttl, ttls);
    }

    @Override
    public String toString() {
        return "RedisCacheProperties[namespace=" + namespace
                + ", ttl=" + ttl
                + ", ttls=" + ttls
                + "]";
    }

    private static final Pattern SEGMENT = Pattern.compile("[a-zA-Z0-9_.-]{1,100}");

    public Duration ttlFor(String region) {
        validateSegment(region);
        return ttls.getOrDefault(region, ttl);
    }

    public String redisKey(String region, String key) {
        validateSegment(region);
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Cache key must not be blank");
        return namespace + ":" + region + ":" + key;
    }

    private static void validateSegment(String name) {
        if (name == null || !SEGMENT.matcher(name).matches()) {
            throw new IllegalArgumentException("Cache namespace and region must match " + SEGMENT);
        }
    }

    private static void validateTtl(Duration duration) {
        if (duration == null || duration.compareTo(Duration.ofMillis(1)) < 0) {
            throw new IllegalArgumentException("Cache TTL must be at least 1ms");
        }
    }
}
