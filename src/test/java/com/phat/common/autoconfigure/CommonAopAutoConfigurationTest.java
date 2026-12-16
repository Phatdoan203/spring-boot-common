package com.phat.common.autoconfigure;

import com.phat.common.aop.annotation.AuditLog;
import com.phat.common.aop.annotation.ExecutionTime;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.phat.common.aop.aspect.AuditLogAspect;
import com.phat.common.aop.aspect.ExecutionTimeAspect;
import com.phat.common.aop.audit.AuditEvent;
import com.phat.common.aop.audit.AuditEventPublisher;
import com.phat.common.autoconfigure.configuration.CommonAopAutoConfiguration;
import com.phat.common.context.provider.CurrentUserProvider;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;

import java.util.ArrayList;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CommonAopAutoConfigurationTest {
    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({AopAutoConfiguration.class, CommonAopAutoConfiguration.class})
    static class Consumer {}

    public static class Service {
        @AuditLog(action = "READ", target = "#p0")
        public void read(long id) {}
    }

    @Test
    void consumerBeansOverrideDefaultsAndAdviceRunsOnce() {
        var events = new ArrayList<AuditEvent>();
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(Consumer.class, Service.class);
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test",
                    Map.of("common.aop.audit.trace-id-key", "requestId")));
            context.registerBean("customPublisher", AuditEventPublisher.class, () -> events::add);
            context.registerBean("customUser", CurrentUserProvider.class, () -> () -> "actor");
            context.refresh();
            try (var ignored = MDC.putCloseable("requestId", "r-123")) {
                context.getBean(Service.class).read(9);
            }
            assertEquals(1, events.size());
            assertEquals("r-123", events.getFirst().traceId());
            assertEquals("actor", events.getFirst().actor());
            assertEquals("9", events.getFirst().target());
            assertEquals(1, context.getBeansOfType(ExecutionTimeAspect.class).size());
            assertEquals(1, context.getBeansOfType(AuditLogAspect.class).size());
        }
    }

    public static class Timed {
        @ExecutionTime
        public void work() {}
    }

    @Test
    void recordsMicrometerTimerWhenRegistryIsPresent() {
        var registry = new SimpleMeterRegistry();
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(Consumer.class, Timed.class);
            context.registerBean(MeterRegistry.class, () -> registry);
            context.refresh();
            context.getBean(Timed.class).work();
            var timer = registry.get("common.execution.time")
                    .tags("class", Timed.class.getName(), "method", "work", "outcome", "SUCCESS").timer();
            assertEquals(1, timer.count());
        }
    }

    @Test
    void switchesAreIndependent() {
        check(Map.of(), 1, 1);
        check(Map.of("common.aop.enabled", "false"), 0, 0);
        check(Map.of("spring.aop.auto", "false"), 0, 0);
        check(Map.of("common.aop.execution-time.enabled", "false"), 0, 1);
        check(Map.of("common.aop.audit.enabled", "false"), 1, 0);
    }

    private void check(Map<String, Object> properties, int timing, int audit) {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", properties));
            context.register(Consumer.class);
            context.refresh();
            assertEquals(timing, context.getBeansOfType(ExecutionTimeAspect.class).size());
            assertEquals(audit, context.getBeansOfType(AuditLogAspect.class).size());
            assertEquals(audit, context.getBeansOfType(AuditEventPublisher.class).size());
        }
    }
}
