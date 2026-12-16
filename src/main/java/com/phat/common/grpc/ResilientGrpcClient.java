package com.phat.common.grpc;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.AbstractBlockingStub;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/** One instance per downstream service and failure domain. Reuse it across requests. */
public final class ResilientGrpcClient<S extends AbstractBlockingStub<S>> {
    private final S stub;
    private final long deadlineNanos;
    private final CircuitBreaker breaker;
    private final Semaphore permits;

    public ResilientGrpcClient(String serviceName, S stub, Duration deadline, int maxConcurrentCalls) {
        if (Objects.requireNonNull(serviceName, "serviceName").isBlank()) {
            throw new IllegalArgumentException("serviceName must not be blank");
        }
        this.stub = Objects.requireNonNull(stub, "stub");
        if (stub.getCallOptions().getDeadline() != null) {
            throw new IllegalArgumentException("Use a stub without a preconfigured deadline");
        }
        this.deadlineNanos = Objects.requireNonNull(deadline, "deadline").toNanos();
        if (deadlineNanos <= 0 || maxConcurrentCalls <= 0) {
            throw new IllegalArgumentException("deadline and maxConcurrentCalls must be positive");
        }
        this.permits = new Semaphore(maxConcurrentCalls);
        this.breaker = CircuitBreaker.of(serviceName, CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .permittedNumberOfCallsInHalfOpenState(1)
                .ignoreException(failure -> !isDownstreamFailure(failure))
                .build());
    }

    /** Executes one synchronous unary RPC. The supplied function must consume the deadline-bound stub. */
    public <R> R call(Function<S, R> rpc) {
        Objects.requireNonNull(rpc, "rpc");
        if (!permits.tryAcquire()) {
            throw new RejectedExecutionException("gRPC concurrency limit reached for " + breaker.getName());
        }
        try {
            return breaker.executeSupplier(() -> rpc.apply(
                    stub.withDeadlineAfter(deadlineNanos, TimeUnit.NANOSECONDS)));
        } finally {
            permits.release();
        }
    }

    public CircuitBreaker.State state() {
        return breaker.getState();
    }

    private static boolean isDownstreamFailure(Throwable failure) {
        if (!(failure instanceof StatusRuntimeException status)) {
            return false;
        }
        Status.Code code = status.getStatus().getCode();
        return code == Status.Code.UNAVAILABLE || code == Status.Code.DEADLINE_EXCEEDED;
    }
}
