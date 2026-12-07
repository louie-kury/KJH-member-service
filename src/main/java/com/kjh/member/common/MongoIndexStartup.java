package com.kjh.member.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;

public final class MongoIndexStartup {

    private static final Logger log = LoggerFactory.getLogger(MongoIndexStartup.class);

    private MongoIndexStartup() {
    }

    public static void ensure(String name, Runnable create) {
        try {
            create.run();
        } catch (DataAccessException exception) {
            String message = String.valueOf(exception.getMostSpecificCause().getMessage());
            if (message.contains("not allowed to do action [createIndex]")) {
                log.warn("Mongo index {} was skipped because the database user cannot create indexes", name);
                return;
            }
            throw exception;
        }
    }
}
