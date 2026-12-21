package com.phat.common.autoconfigure;

import com.phat.common.autoconfigure.configuration.CommonSchedulingLockAutoConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;

import javax.sql.DataSource;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class CommonSchedulingLockAutoConfigurationTest {

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration(CommonSchedulingLockAutoConfiguration.class)
    static class Config {
        @Bean
        DataSource dataSource() {
            return mock(DataSource.class);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomProvider {
        static final LockProvider PROVIDER = configuration -> Optional.empty();

        @Bean
        LockProvider customLockProvider() {
            return PROVIDER;
        }
    }

    static AnnotationConfigApplicationContext context(Map<String, Object> properties, Class<?>... classes) {
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", properties));
        context.register(classes);
        context.refresh();
        return context;
    }

    @Test
    void disabledByDefault() {
        try (var context = context(Map.of(), Config.class)) {
            assertTrue(context.getBeansOfType(LockProvider.class).isEmpty());
        }
    }

    @Test
    void enabledCreatesJdbcLockProvider() {
        try (var context = context(Map.of("common.scheduling.lock.enabled", "true"), Config.class)) {
            assertInstanceOf(JdbcTemplateLockProvider.class, context.getBean(LockProvider.class));
        }
    }

    @Test
    void consumerProviderWins() {
        try (var context = context(Map.of("common.scheduling.lock.enabled", "true"),
                Config.class, CustomProvider.class)) {
            assertSame(CustomProvider.PROVIDER, context.getBean(LockProvider.class));
        }
    }

    @Test
    void rejectsUnsafeTableName() {
        var failure = assertThrows(BeanCreationException.class, () -> context(Map.of(
                "common.scheduling.lock.enabled", "true",
                "common.scheduling.lock.table-name", "shedlock; drop table x"), Config.class).close());
        assertTrue(failure.getMostSpecificCause() instanceof IllegalArgumentException, failure.toString());
    }
}
