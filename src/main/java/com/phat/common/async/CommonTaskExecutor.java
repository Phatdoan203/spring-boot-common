package com.phat.common.async;

import com.phat.common.properties.CommonAsyncProperties;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;

public final class CommonTaskExecutor extends ThreadPoolTaskExecutor {
    private final LongAdder saturationCount = new LongAdder();
    private final long shutdownMillis;

    /** Let Spring initialize and shut down each executor declared as a bean. */
    public CommonTaskExecutor(CommonAsyncProperties properties) {
        setCorePoolSize(properties.getCorePoolSize());
        setMaxPoolSize(properties.getMaxPoolSize());
        setQueueCapacity(properties.getQueueCapacity());
        setKeepAliveSeconds(Math.toIntExact(properties.getKeepAlive().getSeconds()));
        setThreadNamePrefix(properties.getThreadNamePrefix());
        setWaitForTasksToCompleteOnShutdown(true);
        shutdownMillis = properties.getShutdownTimeout().toMillis();
        setTaskDecorator(new RequestContextTaskDecorator());
        setRejectedExecutionHandler((task, executor) -> {
            saturationCount.increment();
            if (executor.isShutdown()
                    || properties.getRejectionPolicy() == CommonAsyncProperties.RejectionPolicy.ABORT) {
                throw new RejectedExecutionException("Common executor stopped or saturated");
            }
            task.run();
        });
    }

    @Override
    public void shutdown() {
        var pool = getThreadPoolExecutor();
        pool.shutdown();
        try {
            if (pool.awaitTermination(shutdownMillis, TimeUnit.MILLISECONDS)) return;
            pool.shutdownNow().forEach(this::cancelRemainingTask);
        } catch (InterruptedException interrupted) {
            pool.shutdownNow().forEach(this::cancelRemainingTask);
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public CompletableFuture<Void> submitCompletable(Runnable task) {
        Objects.requireNonNull(task);
        return submitCompletable(() -> {
            task.run();
            return null;
        });
    }

    @Override
    public <T> CompletableFuture<T> submitCompletable(Callable<T> task) {
        var result = new CompletableFuture<T>();
        var submission = new FutureTask<T>(task) {
            @Override
            protected void done() {
                if (isCancelled()) {
                    result.cancel(false);
                    return;
                }
                try {
                    result.complete(get());
                } catch (ExecutionException failure) {
                    result.completeExceptionally(failure.getCause());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    result.completeExceptionally(interrupted);
                }
            }
        };
        execute(submission);
        return result;
    }

    /** Counts submissions handled by the rejection policy, including caller-runs. */
    public long getRejectedCount() { return saturationCount.sum(); }

    public long getCompletedCount() { return getThreadPoolExecutor().getCompletedTaskCount(); }
}
