package com.phat.common.async;

import com.phat.common.context.RequestContext;
import com.phat.common.context.RequestContextHolder;
import com.phat.common.properties.CommonAsyncProperties;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static com.phat.common.properties.CommonAsyncProperties.RejectionPolicy.*;
import static org.junit.jupiter.api.Assertions.*;

class CommonTaskExecutorTest {
    private CommonTaskExecutor executor(CommonAsyncProperties.RejectionPolicy policy) {
        var result = new CommonTaskExecutor(new CommonAsyncProperties(1, 1, 1, Duration.ofSeconds(1),
                "test-worker-", policy, Duration.ofSeconds(5)));
        result.initialize();
        return result;
    }

    @Test
    void workerCopiesContextAndMdcButDoesNotInheritTransaction() throws Exception {
        var executor = executor(ABORT);
        try {
            var failure = new IllegalStateException("task error");
            var context = new RequestContext("t1", "actor");
            TransactionSynchronizationManager.setActualTransactionActive(true);
            try (var scope = RequestContextHolder.open(context); var mdc = MDC.putCloseable("traceId", "t1")) {
                var future = CompletableFuture.supplyAsync(() -> {
                    assertSame(context, RequestContextHolder.current());
                    assertEquals("t1", MDC.get("traceId"));
                    assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
                    throw failure;
                }, executor);
                assertSame(failure, assertThrows(ExecutionException.class, () -> future.get(5, TimeUnit.SECONDS)).getCause());
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            } finally {
                TransactionSynchronizationManager.setActualTransactionActive(false);
            }
            var clean = CompletableFuture.supplyAsync(
                    () -> RequestContextHolder.current() == null && MDC.get("traceId") == null, executor);
            assertTrue(clean.get(5, TimeUnit.SECONDS));
        } finally {
            executor.shutdown();
        }
    }

    @Test
    void decoratorRestoresAnExistingWorkerScopeOnFailure() {
        var submitted = new RequestContext("submitted", null);
        var worker = new RequestContext("worker", null);
        Runnable decorated;
        try (var scope = RequestContextHolder.open(submitted); var mdc = MDC.putCloseable("traceId", "submitted")) {
            decorated = new RequestContextTaskDecorator().decorate(() -> {
                assertSame(submitted, RequestContextHolder.current());
                assertEquals("submitted", MDC.get("traceId"));
                throw new IllegalStateException();
            });
        }
        try (var scope = RequestContextHolder.open(worker); var mdc = MDC.putCloseable("traceId", "worker")) {
            assertThrows(IllegalStateException.class, decorated::run);
            assertSame(worker, RequestContextHolder.current());
            assertEquals("worker", MDC.get("traceId"));
        }
    }

    @Test
    void saturatedPoolRejectsOrRunsOnCallerWithoutLosingContext() throws Exception {
        for (var policy : new CommonAsyncProperties.RejectionPolicy[]{ABORT, CALLER_RUNS}) {
            var executor = executor(policy);
            var started = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            try {
                var running = executor.submit(() -> {
                    started.countDown();
                    await(release);
                });
                assertTrue(started.await(5, TimeUnit.SECONDS));
                var queued = executor.submit(() -> {});
                var context = new RequestContext("caller", null);
                try (var scope = RequestContextHolder.open(context); var mdc = MDC.putCloseable("traceId", "caller")) {
                    var caller = Thread.currentThread();
                    if (policy == ABORT) {
                        assertThrows(TaskRejectedException.class, () -> executor.execute(() -> fail("unexpected")));
                    } else {
                        executor.execute(() -> {
                            assertSame(caller, Thread.currentThread());
                            assertSame(context, RequestContextHolder.current());
                            MDC.put("traceId", "changed");
                        });
                        assertEquals("caller", MDC.get("traceId"));
                    }
                    assertSame(context, RequestContextHolder.current());
                }
                assertEquals(1, executor.getRejectedCount());
                release.countDown();
                queued.get(5, TimeUnit.SECONDS);
                running.get(5, TimeUnit.SECONDS);
            } finally {
                release.countDown();
                executor.shutdown();
            }
            assertThrows(TaskRejectedException.class, () -> executor.execute(() -> fail("unexpected")));
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS));
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError(error);
        }
    }

    @Test
    void shutdownTimeoutCancelsQueuedFutureAndInterruptsRunningTask() throws Exception {
        var executor = new CommonTaskExecutor(new CommonAsyncProperties(1, 1, 1, Duration.ofSeconds(1),
                "shutdown-test-", ABORT, Duration.ofMillis(100)));
        executor.initialize();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        try {
            executor.submit(() -> {
                started.countDown();
                try {
                    release.await();
                } catch (InterruptedException failure) {
                    interrupted.countDown();
                    Thread.currentThread().interrupt();
                }
            });
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var queued = executor.submitCompletable(() -> fail("queued task must be cancelled"));
            executor.shutdown();
            assertTrue(queued.isCancelled());
            assertTrue(interrupted.await(5, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            executor.shutdown();
        }
    }
}
