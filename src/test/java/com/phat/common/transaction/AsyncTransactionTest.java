package com.phat.common.transaction;

import com.phat.common.async.CommonTaskExecutor;
import com.phat.common.properties.CommonAsyncProperties;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AsyncTransactionTest {
    @Test
    void workerStartsAndCommitsItsOwnTransactionWhileCallerRollsBack() throws Exception {
        var ds = mock(DataSource.class, withSettings().mockMaker(MockMakers.PROXY));
        var caller = mock(Connection.class, withSettings().mockMaker(MockMakers.PROXY));
        var worker = mock(Connection.class, withSettings().mockMaker(MockMakers.PROXY));
        when(ds.getConnection()).thenReturn(caller, worker);
        var transactions = new TransactionTemplate(new DataSourceTransactionManager(ds));
        var executor = new CommonTaskExecutor(new CommonAsyncProperties(1, 1, 1, Duration.ofSeconds(1),
                "tx-worker-", CommonAsyncProperties.RejectionPolicy.ABORT, Duration.ofSeconds(5)));
        executor.initialize();
        try {
            transactions.executeWithoutResult(status -> {
                assertTrue(TransactionSynchronizationManager.hasResource(ds));
                var done = CompletableFuture.runAsync(() -> {
                    assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
                    assertFalse(TransactionSynchronizationManager.hasResource(ds));
                    transactions.executeWithoutResult(own -> {
                        assertTrue(own.isNewTransaction());
                        assertTrue(TransactionSynchronizationManager.hasResource(ds));
                    });
                    assertFalse(TransactionSynchronizationManager.hasResource(ds));
                }, executor);
                done.orTimeout(5, TimeUnit.SECONDS).join();
                status.setRollbackOnly();
            });
            verify(worker).commit();
            verify(caller).rollback();
        } finally {
            executor.shutdown();
        }
    }
}
