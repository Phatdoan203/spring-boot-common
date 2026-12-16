package com.phat.common.grpc;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.MethodDescriptor;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.AbstractBlockingStub;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.RejectedExecutionException;

import static org.junit.jupiter.api.Assertions.*;

class ResilientGrpcClientTest {
    private static final Channel CHANNEL = new Channel() {
        @Override
        public String authority() {
            return "test";
        }

        @Override
        public <Q, R> ClientCall<Q, R> newCall(MethodDescriptor<Q, R> method, CallOptions options) {
            throw new UnsupportedOperationException();
        }
    };

    @Test
    void transportFailuresOpenOnlyTheAffectedServiceCircuit() {
        var source = client("source");
        var destination = client("destination");
        for (int i = 0; i < 10; i++) {
            assertThrows(StatusRuntimeException.class, () -> destination.call(stub -> {
                throw Status.INVALID_ARGUMENT.asRuntimeException();
            }));
            assertThrows(StatusRuntimeException.class, () -> source.call(stub -> {
                throw Status.UNAVAILABLE.asRuntimeException();
            }));
        }
        assertEquals(CircuitBreaker.State.CLOSED, destination.state());
        assertEquals(CircuitBreaker.State.OPEN, source.state());
        assertThrows(CallNotPermittedException.class,
                () -> source.call(stub -> fail("An open circuit must skip the RPC")));
    }

    @Test
    void suppliesAFreshDeadlineAndReleasesThePermitAfterFailure() {
        var service = client("source");
        assertThrows(RejectedExecutionException.class,
                () -> service.call(stub -> service.call(inner -> fail("No permit available"))));
        boolean hasActiveDeadline = service.call(stub -> !stub.getCallOptions().getDeadline().isExpired());
        assertTrue(hasActiveDeadline);
    }

    private static ResilientGrpcClient<TestStub> client(String name) {
        return new ResilientGrpcClient<>(name, new TestStub(CHANNEL, CallOptions.DEFAULT),
                Duration.ofSeconds(1), 1);
    }

    private static final class TestStub extends AbstractBlockingStub<TestStub> {
        private TestStub(Channel channel, CallOptions options) {
            super(channel, options);
        }

        @Override
        protected TestStub build(Channel channel, CallOptions options) {
            return new TestStub(channel, options);
        }
    }
}
