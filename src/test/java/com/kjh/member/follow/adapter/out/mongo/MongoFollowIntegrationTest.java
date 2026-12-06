package com.kjh.member.follow.adapter.out.mongo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kjh.member.follow.application.domain.model.Follow;
import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.bson.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.mongodb.core.MongoTemplate;

@EnabledIfEnvironmentVariable(named = "MEMBER_MONGO_TEST_URI", matches = ".+")
class MongoFollowIntegrationTest {

    private static MongoClient client;
    private static MongoTemplate mongo;
    private static MongoFollowAdapter adapter;

    @BeforeAll
    static void connect() {
        client = MongoClients.create(System.getenv("MEMBER_MONGO_TEST_URI"));
        // Only this disposable database is created and removed by the tests.
        mongo = new MongoTemplate(client, "member_it_" + UUID.randomUUID().toString().replace("-", ""));
        adapter = new MongoFollowAdapter(mongo);
        adapter.afterPropertiesSet();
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
    void clearRelationships() {
        mongo.getCollection("follows").deleteMany(new Document());
    }

    @Test
    void storesOnlyRelationshipFieldsAndPreservesCreationTimeOnRetry() {
        Follow follow = relationship();
        assertTrue(adapter.createIfAbsent(follow));
        assertFalse(adapter.createIfAbsent(new Follow(follow.followerId(), follow.followingId(),
                follow.createdAt().plusSeconds(60))));
        Document stored = mongo.getCollection("follows").find().first();
        assertNotNull(stored);
        assertEquals(4, stored.size());
        assertNotNull(stored.getObjectId("_id"));
        assertEquals(follow.followerId().toString(), stored.getString("followerId"));
        assertEquals(follow.followingId().toString(), stored.getString("followingId"));
        assertEquals(Date.from(follow.createdAt()), stored.getDate("createdAt"));
    }

    @Test
    void uniqueIndexRejectsDuplicatePairsEvenOutsideAdapter() {
        Follow follow = relationship();
        adapter.createIfAbsent(follow);
        Document duplicate = new Document("followerId", follow.followerId().toString())
                .append("followingId", follow.followingId().toString())
                .append("createdAt", Date.from(follow.createdAt()));
        var exception = assertThrows(MongoWriteException.class,
                () -> mongo.getCollection("follows").insertOne(duplicate));
        assertEquals(11000, exception.getError().getCode());
        assertEquals(1, mongo.getCollection("follows").countDocuments());
    }

    @Test
    void deletesOnlyRequestedDirectionAndAllowsRefollowWithNewTime() {
        Follow follow = relationship();
        Follow reverse = new Follow(follow.followingId(), follow.followerId(), follow.createdAt());
        Follow other = new Follow(follow.followerId(), UUID.randomUUID(), follow.createdAt());
        adapter.createIfAbsent(follow);
        adapter.createIfAbsent(reverse);
        adapter.createIfAbsent(other);
        assertTrue(adapter.delete(follow.followerId(), follow.followingId()));
        assertFalse(adapter.delete(follow.followerId(), follow.followingId()));
        assertEquals(2, mongo.getCollection("follows").countDocuments());
        assertFalse(adapter.createIfAbsent(reverse));
        assertFalse(adapter.createIfAbsent(other));
        Follow refollow = new Follow(follow.followerId(), follow.followingId(), follow.createdAt().plusSeconds(60));
        assertTrue(adapter.createIfAbsent(refollow));
        Document stored = mongo.getCollection("follows")
                .find(new Document("followerId", follow.followerId().toString())
                        .append("followingId", follow.followingId().toString())).first();
        assertNotNull(stored);
        assertEquals(Date.from(refollow.createdAt()), stored.getDate("createdAt"));
    }

    @Test
    void concurrentFollowCreatesExactlyOneRelationship() throws Exception {
        Follow follow = relationship();
        var executor = Executors.newFixedThreadPool(8);
        var ready = new CountDownLatch(8);
        var start = new CountDownLatch(1);
        try {
            List<java.util.concurrent.Future<Boolean>> results = new ArrayList<>();
            Callable<Boolean> request = () -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent requests did not start");
                }
                return adapter.createIfAbsent(follow);
            };
            for (int i = 0; i < 8; i++) {
                results.add(executor.submit(request));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            int created = 0;
            for (var result : results) {
                if (result.get(10, TimeUnit.SECONDS)) {
                    created++;
                }
            }
            assertEquals(1, created);
            assertEquals(1, mongo.getCollection("follows").countDocuments());
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private static Follow relationship() {
        return new Follow(UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-12-07T00:00:00Z"));
    }
}
