package com.kjh.member.common;

import com.mongodb.MongoException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

// Commits a state change and its outbox event together, retrying transactions MongoDB aborted on write conflicts.
@Component
public final class StoreTransactions {

    private static final int MAX_ATTEMPTS = 3;

    private final TransactionOperations transactions;

    @Autowired
    public StoreTransactions(MongoDatabaseFactory mongo) {
        this(new TransactionTemplate(new MongoTransactionManager(mongo)));
    }

    public StoreTransactions(TransactionOperations transactions) {
        this.transactions = transactions;
    }

    public <T> T execute(Supplier<T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return transactions.execute(status -> work.get());
            } catch (RuntimeException exception) {
                // Without a transaction, concurrent writes to one document used to succeed; keep that behavior.
                if (attempt == MAX_ATTEMPTS || !isTransient(exception)) {
                    throw exception;
                }
                pause(attempt);
            }
        }
    }

    // A conflict fails at once while the other transaction still holds the document, so wait for it to commit.
    private static void pause(int attempt) {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(10, 30) * attempt);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while retrying a transaction", interrupted);
        }
    }

    public void run(Runnable work) {
        execute(() -> {
            work.run();
            return null;
        });
    }

    private static boolean isTransient(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof MongoException mongo
                    && mongo.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL)) {
                return true;
            }
        }
        return false;
    }
}
