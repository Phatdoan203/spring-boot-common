package com.phat.common.aop;

import java.util.Objects;

import com.phat.common.aop.annotation.AuditLog;
import com.phat.common.aop.aspect.AuditLogAspect;
import com.phat.common.aop.audit.AuditEvent;
import com.phat.common.aop.audit.AuditEventPublisher;
import com.phat.common.aop.expression.SpelExpressionResolver;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class AuditLogAspectTest {
    public static final class Item {
        private final long id;
        private final String password;

        public Item(long id, String password) {
            this.id = id;
            this.password = password;
        }

        public long getId() {
            return id;
        }

        public long id() {
            return id;
        }

        public String getPassword() {
            return password;
        }

        public String password() {
            return password;
        }

        @Override
        public boolean equals(Object value) {
            return value instanceof Item other
                    && id == other.id
                    && Objects.equals(password, other.password);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, password);
        }
    }
    public static final class Command {
        private final Item item;

        public Command(Item item) {
            this.item = item;
        }

        public Item getItem() {
            return item;
        }

        public Item item() {
            return item;
        }

        @Override
        public boolean equals(Object value) {
            return value instanceof Command other
                    && Objects.equals(item, other.item);
        }

        @Override
        public int hashCode() {
            return Objects.hash(item);
        }
    }

    public interface Api {
        Command update(Command command);
        void fail(RuntimeException failure);
    }

    public static class Service implements Api {
        @AuditLog(action = "UPDATE", target = "#command.item.id")
        public Command update(Command command) { return command; }

        @AuditLog(action = "FAIL")
        public void fail(RuntimeException failure) { throw failure; }
    }

    private Api proxy(AuditEventPublisher publisher, boolean cglib) {
        var factory = new AspectJProxyFactory(new Service());
        factory.setProxyTargetClass(cglib);
        factory.addAspect(new AuditLogAspect(publisher, () -> "user-7", new SpelExpressionResolver()));
        return factory.getProxy();
    }

    @Test
    void capturesOnlySelectedFieldsAndPreservesReturnAndFailure() {
        for (boolean cglib : new boolean[]{true, false}) {
            var events = new ArrayList<AuditEvent>();
            var service = proxy(events::add, cglib);
            var command = new Command(new Item(42, "secret"));
            var failure = new IllegalStateException("private details");
            try (var ignored = MDC.putCloseable("traceId", "trace-9")) {
                assertSame(command, service.update(command));
                assertSame(failure, assertThrows(IllegalStateException.class, () -> service.fail(failure)));
            }
            assertEquals(List.of(
                    new AuditEvent("UPDATE", "user-7", "42", "trace-9", AuditEvent.Outcome.RETURNED),
                    new AuditEvent("FAIL", "user-7", null, "trace-9", AuditEvent.Outcome.THREW)), events);
        }
    }

    @Test
    void publisherFailureNeverReplacesBusinessResultOrError() {
        var service = proxy(event -> { throw new IllegalStateException("offline"); }, false);
        assertNull(service.update(null));
        var failure = new IllegalArgumentException();
        assertSame(failure, assertThrows(IllegalArgumentException.class, () -> service.fail(failure)));
    }

    @Test
    void resolverAcceptsOnlyReadOnlyIdentifierPaths() throws Exception {
        var resolver = new SpelExpressionResolver();
        var method = Service.class.getMethod("update", Command.class);
        Object[] args = {new Command(new Item(10, "secret"))};
        assertEquals("10", resolver.resolve("#p0.item.id", method, args));
        assertEquals("10", resolver.resolve("#a0.item.id", method, args));
        assertNull(resolver.resolve("#p0.item.id", method, new Object[]{new Command(null)}));
        for (String invalid : List.of("#p0.item.password", "#p0.item", "#p0.class.name",
                "#p0.item.missing", "#p0.item.id()", "T(java.lang.System)", "#p0[", "#bad")) {
            assertNull(resolver.resolve(invalid, method, args), invalid);
        }
    }

    @Test
    void rejectsMultilineTraceAndStillResolvesTargetWhenActorLookupFails() {
        var events = new ArrayList<AuditEvent>();
        var factory = new AspectJProxyFactory(new Service());
        factory.addAspect(new AuditLogAspect(events::add, () -> {
            throw new IllegalStateException("private details");
        }, new SpelExpressionResolver()));
        Api service = factory.getProxy();
        try (var ignored = MDC.putCloseable("traceId", "line1\nline2")) {
            service.update(new Command(new Item(10, "secret")));
        }
        assertEquals(List.of(new AuditEvent("UPDATE", null, "10", null, AuditEvent.Outcome.RETURNED)), events);
    }

    @Test
    void concurrentInvocationsKeepTheirOwnTraceAndTarget() throws Exception {
        var events = new java.util.concurrent.ConcurrentLinkedQueue<AuditEvent>();
        var service = proxy(events::add, true);
        try (var pool = Executors.newFixedThreadPool(4)) {
            var tasks = IntStream.range(0, 30).mapToObj(i -> pool.submit(() -> {
                try (var ignored = MDC.putCloseable("traceId", "trace-" + i)) {
                    service.update(new Command(new Item(i, "secret")));
                }
            })).toList();
            for (var task : tasks) task.get();
        }
        assertEquals(30, events.size());
        events.forEach(e -> assertEquals("trace-" + e.target(), e.traceId()));
    }
}
