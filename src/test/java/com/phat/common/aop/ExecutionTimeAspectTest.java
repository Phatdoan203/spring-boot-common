package com.phat.common.aop;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.phat.common.aop.annotation.ExecutionTime;
import com.phat.common.aop.aspect.ExecutionTimeAspect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class ExecutionTimeAspectTest {
    interface Operations {
        Object echo(Object value);
        CompletableFuture<String> load(CompletableFuture<String> future);
        void fail(RuntimeException error);
        void plain();
    }

    public static class Service implements Operations {
        @ExecutionTime
        public Object echo(Object value) { return value; }

        @ExecutionTime
        public CompletableFuture<String> load(CompletableFuture<String> future) { return future; }

        @ExecutionTime
        public void fail(RuntimeException error) { throw error; }

        public void plain() { internal(); }

        @ExecutionTime
        private void internal() {}

        @ExecutionTime
        public final int fixed() { return 42; }
    }

    private final Logger logger = (Logger) LoggerFactory.getLogger(ExecutionTimeAspect.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    private ch.qos.logback.classic.Level previousLevel;

    @BeforeEach
    void captureLogs() {
        previousLevel = logger.getLevel();
        logger.setLevel(ch.qos.logback.classic.Level.DEBUG); // the default recorder logs at DEBUG
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void detachLogs() {
        logger.detachAppender(logs);
        logs.stop();
        logger.setLevel(previousLevel);
    }

    private Operations proxy(boolean classProxy) {
        var factory = new AspectJProxyFactory(new Service());
        factory.setProxyTargetClass(classProxy);
        factory.addAspect(new ExecutionTimeAspect());
        return factory.getProxy();
    }

    @Test
    void bothProxyTypesLogOnlyAnnotatedMethodsAndPreserveIdentity() {
        for (boolean classProxy : new boolean[]{false, true}) {
            logs.list.clear();
            var service = proxy(classProxy);
            var value = new Object();
            var failure = new IllegalStateException("private details");
            service.plain();
            assertSame(value, service.echo(value));
            assertSame(failure, assertThrows(IllegalStateException.class, () -> service.fail(failure)));
            assertEquals(2, logs.list.size());
            assertLog(0, "echo", "SUCCESS");
            assertLog(1, "fail", "ERROR");
        }
    }

    private void assertLog(int index, String method, String status) {
        var event = logs.list.get(index);
        var prefix = "class=" + Service.class.getName() + " method=" + method + " durationNs=";
        assertTrue(event.getFormattedMessage().startsWith(prefix));
        assertTrue(event.getFormattedMessage().substring(prefix.length()).matches("[0-9]+ status=" + status));
        assertNull(event.getThrowableProxy());
    }

    @Test
    void failingRecorderKeepsResultAndOriginalException() {
        var factory = new AspectJProxyFactory(new Service());
        factory.addAspect(new ExecutionTimeAspect((type, method, nanos, success) -> {
            throw new IllegalStateException("recorder down");
        }));
        Operations service = factory.getProxy();
        var value = new Object();
        assertSame(value, service.echo(value));
        var failure = new IllegalArgumentException();
        assertSame(failure, assertThrows(IllegalArgumentException.class, () -> service.fail(failure)));
    }

    @Test
    void classProxyCannotInterceptFinalOrPrivateMethods() {
        var service = (Service) proxy(true);
        service.plain();
        assertEquals(42, service.fixed());
        assertTrue(logs.list.isEmpty());
    }

    @Test
    void measuresReturnOfFutureWithoutWaitingForCompletion() {
        var future = new CompletableFuture<String>();
        assertSame(future, proxy(false).load(future));
        assertFalse(future.isDone());
        assertLog(0, "load", "SUCCESS");
        future.completeExceptionally(new IllegalStateException());
        assertEquals(1, logs.list.size());
    }

    @Test
    void concurrentCallsKeepIndependentOutcomes() throws Exception {
        var service = proxy(true);
        try (var pool = Executors.newFixedThreadPool(4)) {
            var tasks = IntStream.range(0, 20).mapToObj(i -> pool.submit(() -> {
                if (i % 2 == 0) {
                    assertEquals(i, service.echo(i));
                } else {
                    assertThrows(IllegalArgumentException.class, () -> service.fail(new IllegalArgumentException()));
                }
            })).toList();
            for (var task : tasks) {
                task.get(5, TimeUnit.SECONDS);
            }
        }
        assertEquals(20, logs.list.size());
        assertEquals(10, logs.list.stream().filter(e -> e.getFormattedMessage().contains("method=echo")).count());
        for (int i = 0; i < logs.list.size(); i++) {
            boolean success = logs.list.get(i).getFormattedMessage().contains("method=echo");
            assertLog(i, success ? "echo" : "fail", success ? "SUCCESS" : "ERROR");
        }
    }
}
