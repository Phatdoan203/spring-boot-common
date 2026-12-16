package com.phat.common.starter;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import static org.junit.jupiter.api.Assertions.*;

class StarterIsolationTest {
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class Consumer {}

    @Test
    void consumerStartsWithoutComponentScan() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("org.apache.kafka.clients.producer.Producer"));
        try (var context = new AnnotationConfigApplicationContext(Consumer.class)) {
            assertTrue(context.isActive());
            assertTrue(context.containsBean("auditLogAspect"));
            assertTrue(context.containsBean("executionTimeAspect"));
            assertFalse(context.containsBean("commonRedisCacheService"));
        }
    }

    @Test
    void bootSkipsBothAspectsWithoutAspectJ() {
        var loader = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("org.aspectj.") || name.startsWith("jakarta.persistence.")
                        || name.startsWith("org.springframework.data.") || name.startsWith("org.springframework.jdbc.")
                        || name.startsWith("org.springframework.web.")) throw new ClassNotFoundException(name);
                return super.loadClass(name, resolve);
            }
        };
        try (var context = new AnnotationConfigApplicationContext()) {
            context.setClassLoader(loader);
            context.register(Consumer.class);
            context.refresh();
            assertTrue(context.isActive());
            assertFalse(context.containsBean("auditLogAspect"));
            assertFalse(context.containsBean("executionTimeAspect"));
            assertFalse(context.containsBean("auditEventPublisher"));
            assertFalse(context.containsBean("commonRedisCacheService"));
        }
    }
}
