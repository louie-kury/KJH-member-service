package com.kjh.member.follow.adapter.out.mongo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.domain.model.FollowDirection;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

class MongoFollowAdapterTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final MongoFollowAdapter adapter = new MongoFollowAdapter(mongo);

    @Test
    void reportsStorageFailureInsteadOfTreatingItAsAnExistingRelationship() {
        var failure = new DataAccessResourceFailureException("test database unavailable");
        when(mongo.upsert(any(Query.class), any(Update.class), eq(FollowDocument.class))).thenThrow(failure);
        Follow follow = new Follow(UUID.randomUUID(), UUID.randomUUID(), Instant.now());
        FollowException exception = assertThrows(FollowException.class, () -> adapter.createPending(follow, UUID.randomUUID()));
        assertEquals(FollowException.Reason.SERVICE_UNAVAILABLE, exception.reason());
        assertSame(failure, exception.getCause());
    }

    @Test
    void reportsStorageFailureInsteadOfTreatingItAsAnAbsentRelationship() {
        var failure = new DataAccessResourceFailureException("test database unavailable");
        when(mongo.findAndRemove(any(Query.class), eq(FollowDocument.class))).thenThrow(failure);
        FollowException exception = assertThrows(FollowException.class,
                () -> adapter.delete(UUID.randomUUID(), UUID.randomUUID()));
        assertEquals(FollowException.Reason.SERVICE_UNAVAILABLE, exception.reason());
        assertSame(failure, exception.getCause());
    }

    @Test
    void reportsReadAndCountFailuresInsteadOfReturningEmptyResults() {
        var failure = new DataAccessResourceFailureException("test database unavailable");
        when(mongo.find(any(Query.class), eq(FollowDocument.class))).thenThrow(failure);
        when(mongo.count(any(Query.class), eq(FollowDocument.class))).thenThrow(failure);
        var read = assertThrows(FollowException.class,
                () -> adapter.find(UUID.randomUUID(), FollowDirection.FOLLOWERS, 20, null));
        var count = assertThrows(FollowException.class,
                () -> adapter.count(UUID.randomUUID(), FollowDirection.FOLLOWING));
        assertEquals(FollowException.Reason.SERVICE_UNAVAILABLE, read.reason());
        assertEquals(FollowException.Reason.SERVICE_UNAVAILABLE, count.reason());
        assertSame(failure, read.getCause());
        assertSame(failure, count.getCause());
    }
}
