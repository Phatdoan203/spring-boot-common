package com.phat.common.properties;

import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("common.aop.audit")
public final class AuditProperties {
    private final String traceIdKey;

    public AuditProperties(@DefaultValue("traceId") String traceIdKey) {
        if (traceIdKey == null || traceIdKey.isBlank()) {
            throw new IllegalArgumentException("common.aop.audit.trace-id-key must not be blank");
        }
        this.traceIdKey = traceIdKey;
    }

    public String getTraceIdKey() {
        return traceIdKey;
    }

    public String traceIdKey() {
        return traceIdKey;
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof AuditProperties other
                && Objects.equals(traceIdKey, other.traceIdKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(traceIdKey);
    }

    @Override
    public String toString() {
        return "AuditProperties[traceIdKey=" + traceIdKey
                + "]";
    }
}
