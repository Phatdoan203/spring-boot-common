package com.phat.common.autoconfigure;

import com.phat.common.async.CommonTaskExecutor;
import com.phat.common.autoconfigure.configuration.CommonAsyncAutoConfiguration;
import com.phat.common.context.RequestContext;
import com.phat.common.context.RequestContextHolder;
import org.junit.jupiter.api.Test;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

class CommonAsyncAutoConfigurationTest {
    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({CommonAsyncAutoConfiguration.class, TaskExecutionAutoConfiguration.class,
            com.phat.common.autoconfigure.configuration.CommonAsyncMetricsAutoConfiguration.class})
    @EnableAsync
    static class Config {}

    public static class Service {
        @Async("billing")
        public CompletableFuture<String> billingThread() {
            return CompletableFuture.completedFuture(Thread.currentThread().getName());
        }

        @Async("commonTaskExecutor")
        public CompletableFuture<String> call() {
            return CompletableFuture.completedFuture(Thread.currentThread().getName() + ":"
                    + RequestContextHolder.current().getTraceId());
        }

        @Async("commonTaskExecutor")
        public CompletableFuture<Void> failAsync() {
            throw new IllegalArgumentException("task failed");
        }

        public CompletableFuture<String> selfInvoke() {
            return call();
        }

        @Async("commonTaskExecutor")
        public CompletableFuture<Void> waitForRelease(CountDownLatch started, CountDownLatch release,
                                                       CountDownLatch finished) throws InterruptedException {
            started.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("test task was not released");
                return CompletableFuture.completedFuture(null);
            } finally {
                finished.countDown();
            }
        }
    }

    @Test
    void bindsNamedExecutorsAsQualifiedBeans() throws Exception {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                    "common.async.enabled", true,
                    "common.async.executors.billing.thread-name-prefix", "billing-",
                    "common.async.executors.billing.core-pool-size", 2,
                    "common.async.executors.reports.queue-capacity", 12)));
            context.register(Config.class, Service.class);
            context.refresh();
            assertTrue(context.containsBean("applicationTaskExecutor"));
            assertEquals(2, context.getBean("billing", CommonTaskExecutor.class).getCorePoolSize());
            assertEquals(12, context.getBean("reports", CommonTaskExecutor.class).getQueueCapacity());
            assertEquals("billing-1", context.getBean(Service.class).billingThread().get(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void optsInAndKeepsBootExecutorAvailable() throws Exception {
        try (var disabled = new AnnotationConfigApplicationContext(Config.class)) {
            assertFalse(disabled.containsBean("commonTaskExecutor"));
        }
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                    "common.async.enabled", true, "common.async.thread-name-prefix", "configured-")));
            context.register(Config.class, Service.class);
            context.refresh();
            assertTrue(context.containsBean("applicationTaskExecutor"));
            assertInstanceOf(CommonTaskExecutor.class, context.getBean("commonTaskExecutor"));
            var service = context.getBean(Service.class);
            try (var ignored = RequestContextHolder.open(new RequestContext("t1", null))) {
                assertEquals("configured-1:t1", service.call().get(5, TimeUnit.SECONDS));
                assertEquals(Thread.currentThread().getName() + ":t1", service.selfInvoke().join());
            }
            var failure = assertThrows(ExecutionException.class, () -> service.failAsync().get(5, TimeUnit.SECONDS));
            assertInstanceOf(IllegalArgumentException.class, failure.getCause());
            var started = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var finished = new CountDownLatch(1);
            var waiting = service.waitForRelease(started, release, finished);
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                var timeout = assertThrows(ExecutionException.class,
                        () -> waiting.orTimeout(50, TimeUnit.MILLISECONDS).get(5, TimeUnit.SECONDS));
                assertInstanceOf(TimeoutException.class, timeout.getCause());
                assertEquals(1, finished.getCount());
            } finally {
                release.countDown();
            }
            assertTrue(finished.await(5, TimeUnit.SECONDS));
            var registry = new SimpleMeterRegistry();
            try {
                context.getBean("commonAsyncMeterBinder", MeterBinder.class).bindTo(registry);
                assertNotNull(registry.get("common.async.active").tag("executor", "commonTaskExecutor").gauge());
                assertEquals(0, registry.get("common.async.rejected").tag("executor", "commonTaskExecutor")
                        .functionCounter().count());
            } finally {
                registry.close();
            }
        }
    }
}
