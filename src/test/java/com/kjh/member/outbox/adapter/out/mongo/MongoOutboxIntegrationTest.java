package com.kjh.member.outbox.adapter.out.mongo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kjh.member.common.StoreTransactions;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.bson.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.mongodb.core.MongoTemplate;

@EnabledIfEnvironmentVariable(named = "MEMBER_MONGO_TEST_URI", matches = ".+")
class MongoOutboxIntegrationTest {

    private static MongoClient client;
    private static MongoTemplate mongo;
    private static MongoOutboxAdapter outbox;
    private static StoreTransactions transactions;

    @BeforeAll
    static void connect() {
        client = MongoClients.create(System.getenv("MEMBER_MONGO_TEST_URI"));
        // Use a fresh database so no application or existing test-account data is changed.
        mongo = new MongoTemplate(client, "member_it_" + UUID.randomUUID().toString().replace("-", ""));
        outbox = new MongoOutboxAdapter(mongo);
        outbox.afterPropertiesSet();
        transactions = new StoreTransactions(mongo.getMongoDatabaseFactory());
    }

    @AfterAll
    static void disconnect() {
        if (mongo != null) {
            mongo.getDb().drop();
        }
        if (client != null) {
            client.close();
        }
    }

    @BeforeEach
    void clean() {
        mongo.getCollection("outbox").deleteMany(new Document());
        mongo.getCollection("outbox_sequences").deleteMany(new Document());
    }

    @Test
    void commitOrderWinsEvenWhenObjectIdsAreReversed() {
        UUID member = UUID.randomUUID();
        OutboxEvent first = nickname(member, "A");
        OutboxEvent second = nickname(member, "B");
        transactions.run(() -> outbox.append(first));
        transactions.run(() -> outbox.append(second));
        // Another process in the same second may issue a smaller ObjectId for the later commit.
        var stored = mongo.getCollection("outbox");
        Document a = stored.find(new Document("eventId", first.eventId().toString())).first();
        Document b = stored.find(new Document("eventId", second.eventId().toString())).first();
        stored.deleteMany(new Document());
        Object aId = a.get("_id");
        a.put("_id", b.get("_id"));
        b.put("_id", aId);
        stored.insertMany(List.of(a, b));

        assertEquals(List.of(first.eventId(), second.eventId()),
                outbox.findUnpublished(10, Set.of()).stream().map(OutboxEvent::eventId).toList());
    }

    @Test
    void concurrentFirstEventsOfOneAggregateGetDistinctSequences() throws Exception {
        UUID member = UUID.randomUUID();
        var executor = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Void>> appends = new ArrayList<>();
            for (String name : List.of("A", "B")) {
                appends.add(() -> {
                    transactions.run(() -> outbox.append(nickname(member, name)));
                    return null;
                });
            }
            for (var result : executor.invokeAll(appends)) {
                result.get();
            }
        } finally {
            executor.shutdownNow();
        }
        List<Long> sequences = new ArrayList<>();
        mongo.getCollection("outbox").find().forEach(document -> sequences.add(document.getLong("sequence")));
        assertEquals(Set.of(1L, 2L), Set.copyOf(sequences));
    }

    @Test
    void excludedAggregatesAreSkipped() {
        UUID blocked = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        OutboxEvent blockedEvent = nickname(blocked, "A");
        OutboxEvent otherEvent = nickname(other, "B");
        transactions.run(() -> {
            outbox.append(blockedEvent);
            outbox.append(otherEvent);
        });

        assertEquals(List.of(otherEvent.eventId()),
                outbox.findUnpublished(10, Set.of(blocked)).stream().map(OutboxEvent::eventId).toList());
    }

    private static OutboxEvent nickname(UUID member, String nickname) {
        return OutboxEvent.create("member.profile.updated", member, Map.of("nickname", nickname), Instant.now());
    }
}
