package com.phat.common.transaction;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Objects;

/** Registers synchronous callbacks against the current Spring-managed transaction. */
public final class TransactionCallbacks {
    private TransactionCallbacks() {}

    public static void afterCommit(Runnable action) {
        requireSynchronization();
        register(action, true);
    }

    public static void afterRollback(Runnable action) {
        requireSynchronization();
        register(action, false);
    }

    /** Executes immediately outside a transaction. Returns false if synchronization is unavailable. */
    public static boolean afterCommitOrNow(Runnable action) {
        Objects.requireNonNull(action);
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            action.run();
            return true;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return false;
        register(action, true);
        return true;
    }

    private static void requireSynchronization() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("An active Spring transaction with synchronization is required");
        }
    }

    private static void register(Runnable action, boolean onCommit) {
        Objects.requireNonNull(action);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                if (onCommit) action.run();
            }

            @Override
            public void afterCompletion(int status) {
                if (!onCommit && status == STATUS_ROLLED_BACK) action.run();
            }
        });
    }
}
