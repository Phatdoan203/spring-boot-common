package com.phat.common.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.Objects;

/**
 * Settings for the ShedLock JDBC lock provider ({@code common.scheduling.lock.*}).
 * The default lockAtMostFor is read by {@code @EnableSchedulerLock} through a placeholder
 * and is validated here so a bad value fails at startup.
 */
@ConfigurationProperties("common.scheduling.lock")
public final class SchedulingLockProperties {
    private static final String TABLE_NAME_PATTERN = "[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)?";

    private final String tableName;
    private final Duration defaultLockAtMostFor;
    private final boolean useDbTime;

    public SchedulingLockProperties(@DefaultValue("shedlock") String tableName,
                                    @DefaultValue("PT10M") Duration defaultLockAtMostFor,
                                    @DefaultValue("true") boolean useDbTime) {
        if (tableName == null || !tableName.matches(TABLE_NAME_PATTERN)) {
            throw new IllegalArgumentException("table-name must be a plain SQL identifier, optionally schema-qualified");
        }
        if (defaultLockAtMostFor == null || defaultLockAtMostFor.isZero() || defaultLockAtMostFor.isNegative()) {
            throw new IllegalArgumentException("default-lock-at-most-for must be positive");
        }
        this.tableName = tableName;
        this.defaultLockAtMostFor = defaultLockAtMostFor;
        this.useDbTime = useDbTime;
    }

    public String getTableName() { return tableName; }
    public String tableName() { return tableName; }
    public Duration getDefaultLockAtMostFor() { return defaultLockAtMostFor; }
    public Duration defaultLockAtMostFor() { return defaultLockAtMostFor; }
    public boolean isUseDbTime() { return useDbTime; }
    public boolean useDbTime() { return useDbTime; }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof SchedulingLockProperties that)) return false;
        return useDbTime == that.useDbTime && tableName.equals(that.tableName)
                && defaultLockAtMostFor.equals(that.defaultLockAtMostFor);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tableName, defaultLockAtMostFor, useDbTime);
    }

    @Override
    public String toString() {
        return "SchedulingLockProperties{tableName='" + tableName + "', defaultLockAtMostFor="
                + defaultLockAtMostFor + ", useDbTime=" + useDbTime + '}';
    }
}
