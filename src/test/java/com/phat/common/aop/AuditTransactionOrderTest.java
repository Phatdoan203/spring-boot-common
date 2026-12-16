package com.phat.common.aop;

import com.phat.common.aop.annotation.AuditLog;
import com.phat.common.aop.annotation.ExecutionTime;
import com.phat.common.aop.aspect.AuditLogAspect;
import com.phat.common.aop.aspect.ExecutionTimeAspect;
import com.phat.common.aop.expression.SpelExpressionResolver;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AuditTransactionOrderTest {
    @Configuration(proxyBeanMethods = false)
    @EnableAspectJAutoProxy
    @EnableTransactionManagement
    static class Config {}

    public static class Service {
        private final List<String> calls;
        Service(List<String> calls) { this.calls = calls; }

        @Transactional
        @ExecutionTime
        @AuditLog(action = "WRITE")
        public void write() { calls.add("method"); }
    }

    // Spring handles propagation and completion. This single-threaded test resource records physical boundaries.
    static class RecordingManager extends AbstractPlatformTransactionManager {
        final List<String> calls = new ArrayList<>();
        boolean active;
        boolean failCommit;

        protected Object doGetTransaction() { return this; }
        protected boolean isExistingTransaction(Object tx) { return active; }
        protected void doBegin(Object tx, TransactionDefinition definition) {
            active = true;
            calls.add("begin");
        }
        protected void doCommit(DefaultTransactionStatus status) {
            calls.add("commit");
            if (failCommit) throw new TransactionSystemException("commit failed");
        }
        protected void doRollback(DefaultTransactionStatus status) { calls.add("rollback"); }
        protected void doCleanupAfterCompletion(Object tx) { active = false; }
    }

    @Test
    void auditSeesCommitFailureButCannotPredictOuterRollback() {
        var manager = new RecordingManager();
        var calls = manager.calls;
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(Config.class, ExecutionTimeAspect.class);
            context.registerBean(RecordingManager.class, () -> manager);
            context.registerBean(Service.class, () -> new Service(calls));
            context.registerBean(AuditLogAspect.class, () -> new AuditLogAspect(
                    event -> calls.add(event.outcome().name()), () -> null, new SpelExpressionResolver()));
            context.refresh();
            var service = context.getBean(Service.class);
            service.write();
            assertEquals(List.of("begin", "method", "commit", "RETURNED"), calls);

            calls.clear();
            manager.failCommit = true;
            assertThrows(TransactionSystemException.class, service::write);
            assertEquals(List.of("begin", "method", "commit", "THREW"), calls);

            calls.clear();
            manager.failCommit = false;
            new TransactionTemplate(manager).executeWithoutResult(status -> {
                service.write();
                status.setRollbackOnly();
            });
            assertEquals(List.of("begin", "method", "RETURNED", "rollback"), calls);
        }
    }
}
