package com.phat.common.autoconfigure.configuration;

import com.phat.common.properties.SchedulingLockProperties;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * Distributed lock for {@code @Scheduled} jobs shared by several instances (ShedLock + JDBC).
 * Disabled by default; enable with {@code common.scheduling.lock.enabled=true}.
 * The consumer owns the lock table (migration) and {@code @EnableScheduling}.
 */
@AutoConfiguration(afterName = "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration")
@ConditionalOnProperty(name = "common.scheduling.lock.enabled", havingValue = "true")
@EnableConfigurationProperties(SchedulingLockProperties.class)
public class CommonSchedulingLockAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {
            "net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock",
            "net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider",
            "org.springframework.jdbc.core.JdbcTemplate"})
    @ConditionalOnSingleCandidate(DataSource.class)
    @EnableSchedulerLock(defaultLockAtMostFor = "${common.scheduling.lock.default-lock-at-most-for:PT10M}")
    static class JdbcSchedulingLockConfiguration {

        @Bean
        @ConditionalOnMissingBean(LockProvider.class)
        LockProvider commonLockProvider(DataSource dataSource, SchedulingLockProperties properties) {
            var builder = JdbcTemplateLockProvider.Configuration.builder()
                    .withJdbcTemplate(new JdbcTemplate(dataSource))
                    .withTableName(properties.getTableName());
            if (properties.isUseDbTime()) {
                builder.usingDbTime();
            }
            return new JdbcTemplateLockProvider(builder.build());
        }
    }
}
