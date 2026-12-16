package com.phat.common.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties("common.async")
public final class CommonAsyncProperties {
    public enum RejectionPolicy { ABORT, CALLER_RUNS }

    private final int corePoolSize;
    private final int maxPoolSize;
    private final int queueCapacity;
    private final Duration keepAlive;
    private final String threadNamePrefix;
    private final RejectionPolicy rejectionPolicy;
    private final Duration shutdownTimeout;

    public CommonAsyncProperties(@DefaultValue("4") int corePoolSize, @DefaultValue("8") int maxPoolSize,
                                 @DefaultValue("100") int queueCapacity, @DefaultValue("60s") Duration keepAlive,
                                 @DefaultValue("common-async-") String threadNamePrefix,
                                 @DefaultValue("ABORT") RejectionPolicy rejectionPolicy,
                                 @DefaultValue("15s") Duration shutdownTimeout) {
        if (corePoolSize < 1 || maxPoolSize < corePoolSize || queueCapacity < 0) {
            throw new IllegalArgumentException("Expected 1 <= core-pool-size <= max-pool-size and queue-capacity >= 0");
        }
        if (keepAlive == null || keepAlive.isNegative() || keepAlive.getNano() != 0
                || keepAlive.getSeconds() > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("keep-alive must be whole non-negative seconds within integer range");
        }
        if (shutdownTimeout == null || shutdownTimeout.isZero() || shutdownTimeout.isNegative()
                || shutdownTimeout.compareTo(Duration.ofMillis(1)) < 0
                || shutdownTimeout.compareTo(Duration.ofMillis(Integer.MAX_VALUE)) > 0) {
            throw new IllegalArgumentException("shutdown-timeout must be between 1ms and Integer.MAX_VALUE milliseconds");
        }
        if (threadNamePrefix == null || threadNamePrefix.isBlank() || rejectionPolicy == null) {
            throw new IllegalArgumentException("A thread-name-prefix and rejection-policy are required");
        }
        this.corePoolSize = corePoolSize;
        this.maxPoolSize = maxPoolSize;
        this.queueCapacity = queueCapacity;
        this.keepAlive = keepAlive;
        this.threadNamePrefix = threadNamePrefix;
        this.rejectionPolicy = rejectionPolicy;
        this.shutdownTimeout = shutdownTimeout;
    }

    public int getCorePoolSize() { return corePoolSize; }
    public int getMaxPoolSize() { return maxPoolSize; }
    public int getQueueCapacity() { return queueCapacity; }
    public Duration getKeepAlive() { return keepAlive; }
    public String getThreadNamePrefix() { return threadNamePrefix; }
    public RejectionPolicy getRejectionPolicy() { return rejectionPolicy; }
    public Duration getShutdownTimeout() { return shutdownTimeout; }
}
