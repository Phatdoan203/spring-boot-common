package com.phat.common.transaction;

import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TransactionCallbacksTest {
    @EnableTransactionManagement
    static class Config {}

    public static class RollbackRules {
        @Transactional
        public void checked() throws java.io.IOException {
            throw new java.io.IOException("checked");
        }

        @Transactional(rollbackFor = java.io.IOException.class)
        public void checkedWithRollback() throws java.io.IOException {
            throw new java.io.IOException("checked");
        }

        @Transactional
        public void swallowed() {
            try {
                throw new IllegalStateException("caught within the method");
            } catch (IllegalStateException ignored) {
                // The interceptor sees normal completion.
            }
        }
    }

    @Test
    void checkedAndSwallowedExceptionsFollowSpringRollbackRules() throws Exception {
        var ds = mock(DataSource.class, withSettings().mockMaker(MockMakers.PROXY));
        var connection = mock(Connection.class, withSettings().mockMaker(MockMakers.PROXY));
        when(ds.getConnection()).thenReturn(connection);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(Config.class, RollbackRules.class);
            context.registerBean(DataSourceTransactionManager.class, () -> new DataSourceTransactionManager(ds));
            context.refresh();
            var service = context.getBean(RollbackRules.class);
            assertThrows(java.io.IOException.class, service::checked);
            assertThrows(java.io.IOException.class, service::checkedWithRollback);
            service.swallowed();
        }
        verify(connection, times(2)).commit();
        verify(connection).rollback();
    }

    static class Listener {
        final List<String> received = new ArrayList<>();

        @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
        public void before(String event) { received.add("before " + event); }

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        public void committed(String event) { received.add("committed " + event); }

        @TransactionalEventListener(phase = TransactionPhase.AFTER_ROLLBACK)
        public void rolledBack(String event) { received.add("rolled back " + event); }
    }

    @Test
    void transactionalEventsFollowTheSelectedPhase() throws Exception {
        var ds = mock(DataSource.class, withSettings().mockMaker(MockMakers.PROXY));
        var connection = mock(Connection.class, withSettings().mockMaker(MockMakers.PROXY));
        when(ds.getConnection()).thenReturn(connection);
        var manager = new DataSourceTransactionManager(ds);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(Config.class, Listener.class);
            context.registerBean(DataSourceTransactionManager.class, () -> manager);
            context.refresh();
            var listener = context.getBean(Listener.class);
            var tx = new TransactionTemplate(manager);
            context.publishEvent("outside");
            tx.executeWithoutResult(status -> context.publishEvent("saved"));
            tx.executeWithoutResult(status -> {
                context.publishEvent("discarded");
                status.setRollbackOnly();
            });
            assertEquals(List.of("before saved", "committed saved", "rolled back discarded"), listener.received);
        }
    }
    @Test
    void plainCallsRequireATransactionUnlessExplicitlyAllowed() {
        assertThrows(IllegalStateException.class, () -> TransactionCallbacks.afterCommit(() -> fail("ran")));
        assertThrows(IllegalStateException.class, () -> TransactionCallbacks.afterRollback(() -> fail("ran")));
        var events = new ArrayList<String>();
        assertTrue(TransactionCallbacks.afterCommitOrNow(() -> events.add("now")));
        assertEquals(List.of("now"), events);
    }

    @Test
    void callbacksFollowPhysicalCompletionAndRollbackOnlyPropagates() throws Exception {
        var ds = mock(DataSource.class, withSettings().mockMaker(MockMakers.PROXY));
        var connection = mock(Connection.class, withSettings().mockMaker(MockMakers.PROXY));
        when(ds.getConnection()).thenReturn(connection);
        var events = new ArrayList<String>();
        doAnswer(call -> events.add("db commit")).when(connection).commit();
        doAnswer(call -> events.add("db rollback")).when(connection).rollback();
        var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        tx.executeWithoutResult(status -> {
            TransactionCallbacks.afterCommit(() -> events.add("after commit"));
            TransactionCallbacks.afterRollback(() -> fail("rolled back"));
            assertTrue(events.isEmpty());
        });
        assertEquals(List.of("db commit", "after commit"), events);

        events.clear();
        assertThrows(UnexpectedRollbackException.class, () -> tx.executeWithoutResult(outer -> {
            TransactionCallbacks.afterCommit(() -> fail("committed"));
            TransactionCallbacks.afterRollback(() -> events.add("after rollback"));
            tx.executeWithoutResult(inner -> inner.setRollbackOnly());
            assertTrue(events.isEmpty());
        }));
        assertEquals(List.of("db rollback", "after rollback"), events);
    }
}
