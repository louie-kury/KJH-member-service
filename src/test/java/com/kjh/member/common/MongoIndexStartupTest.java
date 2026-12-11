package com.kjh.member.common;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.stream.Stream;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.springframework.data.mongodb.core.index.IndexOperations;

class MongoIndexStartupTest {

    private final IndexOperations indexes = Mockito.mock(IndexOperations.class);
    private final Index required = new Index().on("first", Direction.ASC).on("second", Direction.DESC)
            .unique().named("required");

    @Test
    void usesAnExistingMatchingIndexWithoutCreatePermission() {
        when(indexes.getIndexInfo()).thenReturn(List.of(info(requiredDocument())));
        when(indexes.createIndex(required)).thenThrow(denied());

        assertDoesNotThrow(() -> MongoIndexStartup.ensure(indexes, required));

        verify(indexes, never()).createIndex(required);
    }

    @Test
    void createsAndVerifiesAMissingIndex() {
        when(indexes.getIndexInfo()).thenReturn(List.of(), List.of(info(requiredDocument())));

        MongoIndexStartup.ensure(indexes, required);

        verify(indexes).createIndex(required);
    }

    @Test
    void refusesAMissingIndexWhenCreationIsDenied() {
        var failure = denied();
        when(indexes.getIndexInfo()).thenReturn(List.of());
        when(indexes.createIndex(required)).thenThrow(failure);

        assertSame(failure, assertThrows(InvalidDataAccessApiUsageException.class,
                () -> MongoIndexStartup.ensure(indexes, required)));
    }

    @Test
    void verifiesTheIndexAfterCreationInsteadOfTrustingItsReturnValue() {
        when(indexes.getIndexInfo()).thenReturn(List.of());
        when(indexes.createIndex(required)).thenReturn("required");

        assertThrows(IllegalStateException.class, () -> MongoIndexStartup.ensure(indexes, required));
    }

    @Test
    void propagatesIndexLookupFailure() {
        var failure = new DataAccessResourceFailureException("cannot list indexes");
        when(indexes.getIndexInfo()).thenThrow(failure);

        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> MongoIndexStartup.ensure(indexes, required)));
        verify(indexes, never()).createIndex(required);
    }

    @ParameterizedTest
    @MethodSource("incompatibleIndexes")
    void rejectsAnExistingIndexWithDifferentKeysOrOptions(Document actual) {
        when(indexes.getIndexInfo()).thenReturn(List.of(info(actual)));

        assertThrows(IllegalStateException.class, () -> MongoIndexStartup.ensure(indexes, required));
        verify(indexes, never()).createIndex(required);
    }

    static Stream<Document> incompatibleIndexes() {
        return Stream.of(
                requiredDocument().append("key", new Document("second", -1).append("first", 1)),
                requiredDocument().append("key", new Document("first", -1).append("second", -1)),
                requiredDocument().append("key", new Document("first", 1)),
                requiredDocument().append("key", new Document("first", 1).append("second", -1).append("third", 1)),
                requiredDocument().append("unique", false),
                requiredDocument().append("sparse", true),
                requiredDocument().append("partialFilterExpression", new Document("active", true)),
                requiredDocument().append("expireAfterSeconds", 0L),
                requiredDocument().append("collation", new Document("locale", "en")),
                requiredDocument().append("hidden", true));
    }

    @Test
    void acceptsZeroSecondTtlAndIgnoresServerMetadata() {
        Index ttl = new Index().on("pendingUntil", Direction.ASC).expire(0).named("ttl");
        Document actual = new Document("name", "ttl").append("key", new Document("pendingUntil", 1))
                .append("expireAfterSeconds", 0L).append("v", 2).append("ns", "test.follow");
        when(indexes.getIndexInfo()).thenReturn(List.of(info(actual)));

        assertDoesNotThrow(() -> MongoIndexStartup.ensure(indexes, ttl));
        verify(indexes, never()).createIndex(ttl);
    }

    @Test
    void rejectsAnIncorrectTtlDuration() {
        Index ttl = new Index().on("publishedAt", Direction.ASC).expire(604800).named("ttl");
        Document actual = new Document("name", "ttl").append("key", new Document("publishedAt", 1))
                .append("expireAfterSeconds", 0);
        when(indexes.getIndexInfo()).thenReturn(List.of(info(actual)));

        assertThrows(IllegalStateException.class, () -> MongoIndexStartup.ensure(indexes, ttl));
        verify(indexes, never()).createIndex(ttl);
    }

    private static Document requiredDocument() {
        return new Document("name", "required").append("key", new Document("first", 1).append("second", -1))
                .append("unique", true);
    }

    private static IndexInfo info(Document document) {
        return IndexInfo.indexInfoOf(document);
    }

    private static InvalidDataAccessApiUsageException denied() {
        return new InvalidDataAccessApiUsageException("not allowed to do action [createIndex]");
    }
}
