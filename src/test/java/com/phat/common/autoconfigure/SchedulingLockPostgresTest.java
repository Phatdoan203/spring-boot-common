package com.phat.common.autoconfigure;

import com.phat.common.autoconfigure.configuration.CommonSchedulingLockAutoConfiguration;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static com.phat.common.autoconfigure.CommonSchedulingLockAutoConfigurationTest.context;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class SchedulingLockPostgresTest {
    @Container
    static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:17");

    private static final Map<String, Object> ENABLED = Map.of("common.scheduling.lock.enabled", "true");

    @BeforeAll
    static void createLockTable() {
        new JdbcTemplate(dataSource()).execute("""
                CREATE TABLE shedlock (
                    name varchar(64) PRIMARY KEY, lock_until timestamp NOT NULL,
                    locked_at timestamp NOT NULL, locked_by varchar(255) NOT NULL)""");
    }

    static DataSource dataSource() {
        return new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
    }

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration(CommonSchedulingLockAutoConfiguration.class)
    static class PostgresConfig {
        @Bean
        DataSource dataSource() {
            return SchedulingLockPostgresTest.dataSource();
        }

        @Bean
        LockedJob lockedJob() {
            return new LockedJob();
        }
    }

    static class LockedJob {
        private final AtomicInteger runs = new AtomicInteger();

        @SchedulerLock(name = "common-test-job", lockAtLeastFor = "PT1M")
        public void run() {
            runs.incrementAndGet();
        }

        // Read through a method: the bean is a CGLIB proxy whose own fields are not initialized.
        public int runs() {
            return runs.get();
        }
    }

    @Test
    void secondInstanceCannotTakeHeldLock() {
        try (var first = context(ENABLED, PostgresConfig.class);
             var second = context(ENABLED, PostgresConfig.class)) {
            var config = new LockConfiguration(Instant.now(), "common-test-lock", Duration.ofMinutes(1), Duration.ZERO);
            Optional<SimpleLock> held = first.getBean(LockProvider.class).lock(config);
            assertTrue(held.isPresent());
            assertTrue(second.getBean(LockProvider.class).lock(config).isEmpty());

            held.get().unlock();
            second.getBean(LockProvider.class).lock(config)
                    .ifPresentOrElse(SimpleLock::unlock, () -> fail("lock should be free after unlock"));
        }
    }

    @Test
    void annotatedMethodIsSkippedWhileLockIsHeld() {
        try (var context = context(ENABLED, PostgresConfig.class)) {
            var job = context.getBean(LockedJob.class);
            job.run();
            job.run(); // lockAtLeastFor keeps the lock, so the second call is skipped
            assertEquals(1, job.runs());
            String lockedBy = new JdbcTemplate(dataSource()).queryForObject(
                    "SELECT locked_by FROM shedlock WHERE name = 'common-test-job'", String.class);
            assertNotNull(lockedBy);
        }
    }
}
