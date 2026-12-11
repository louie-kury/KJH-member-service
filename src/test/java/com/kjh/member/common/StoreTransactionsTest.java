package com.kjh.member.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mongodb.MongoException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionOperations;

class StoreTransactionsTest {

    private final StoreTransactions transactions = new StoreTransactions(TransactionOperations.withoutTransaction());
    private final AtomicInteger attempts = new AtomicInteger();

    @Test
    void retriesWriteConflictUntilTheTransactionCommits() {
        String result = transactions.execute(() -> {
            if (attempts.incrementAndGet() < 3) {
                throw wrapped(writeConflict());
            }
            return "committed";
        });
        assertEquals("committed", result);
        assertEquals(3, attempts.get());
    }

    @Test
    void reportsWriteConflictAfterThreeAttempts() {
        RuntimeException conflict = wrapped(writeConflict());
        assertSame(conflict, assertThrows(RuntimeException.class, () -> transactions.run(() -> {
            attempts.incrementAndGet();
            throw conflict;
        })));
        assertEquals(3, attempts.get());
    }

    @Test
    void doesNotRetryOtherFailures() {
        RuntimeException failure = new IllegalStateException("not transient");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> transactions.run(() -> {
            attempts.incrementAndGet();
            throw failure;
        })));
        assertEquals(1, attempts.get());
    }

    private static MongoException writeConflict() {
        MongoException exception = new MongoException(112, "WriteConflict");
        exception.addLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL);
        return exception;
    }

    // Adapters translate driver errors, so the label is found through the cause chain.
    private static RuntimeException wrapped(MongoException cause) {
        return new DataIntegrityViolationException("translated", cause);
    }
}
