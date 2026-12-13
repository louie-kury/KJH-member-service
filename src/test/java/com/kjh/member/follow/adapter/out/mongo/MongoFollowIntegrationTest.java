package com.kjh.member.follow.adapter.out.mongo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kjh.member.common.StoreTransactions;
import com.kjh.member.outbox.adapter.out.mongo.MongoOutboxAdapter;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import com.kjh.member.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.member.follow.adapter.in.web.FollowController;
import com.kjh.member.follow.adapter.in.web.FollowReadController;
import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowDirection;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.port.out.FollowStorePort;
import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import com.kjh.member.follow.application.domain.service.FollowService;
import com.kjh.member.follow.application.domain.service.ReadFollowService;
import com.kjh.member.profile.adapter.out.mongo.MongoProfileAdapter;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.security.InternalTokenFilter;
import com.kjh.member.security.InternalTokenVerifier;
import com.kjh.member.withdrawal.application.domain.service.WithdrawalService;
import com.mongodb.ExplainVerbosity;
import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.Optional;
import java.util.List;
import java.util.HashSet;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

@EnabledIfEnvironmentVariable(named = "MEMBER_MONGO_TEST_URI", matches = ".+")
class MongoFollowIntegrationTest {

    private static final String SECRET = "member-test-secret-for-hmac-32-bytes";
    private static MongoClient client;
    private static MongoTemplate mongo;
    private static MongoFollowAdapter adapter;
    private static MongoProfileAdapter profiles;
    private static MongoOutboxAdapter outbox;
    private static StoreTransactions transactions;
    private MockMvc mvc;

    @BeforeAll
    static void connect() {
        client = MongoClients.create(System.getenv("MEMBER_MONGO_TEST_URI"));
        // Only this disposable database is created and removed by the tests.
        mongo = new MongoTemplate(client, "member_it_" + UUID.randomUUID().toString().replace("-", ""));
        adapter = new MongoFollowAdapter(mongo);
        adapter.afterPropertiesSet();
        profiles = new MongoProfileAdapter(mongo);
        profiles.afterPropertiesSet();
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
    void clearRelationships() {
        mongo.getCollection("follows").deleteMany(new Document());
        mongo.getCollection("profiles").deleteMany(new Document());
        mongo.getCollection("outbox").deleteMany(new Document());
        mvc = MockMvcBuilders.standaloneSetup(
                        new FollowController(new FollowService(adapter, profiles, outbox, transactions)),
                        new FollowReadController(new ReadFollowService(adapter, profiles)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new InternalTokenFilter(new InternalTokenVerifier(SECRET), JsonMapper.builder().build()))
                .build();
    }

    @Test
    void storesOnlyRelationshipFieldsAndPreservesCreationTimeOnRetry() {
        Follow follow = relationship();
        assertTrue(create(follow));
        assertFalse(create(new Follow(follow.followerId(), follow.followingId(),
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
        create(follow);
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
        create(follow);
        create(reverse);
        create(other);
        assertTrue(adapter.delete(follow.followerId(), follow.followingId()));
        assertFalse(adapter.delete(follow.followerId(), follow.followingId()));
        assertEquals(2, mongo.getCollection("follows").countDocuments());
        assertFalse(create(reverse));
        assertFalse(create(other));
        Follow refollow = new Follow(follow.followerId(), follow.followingId(), follow.createdAt().plusSeconds(60));
        assertTrue(create(refollow));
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
                UUID token = UUID.randomUUID();
                adapter.createPending(follow, token);
                return adapter.confirm(follow.followerId(), follow.followingId(), token);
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
            // Racers take over the same pending pair, so at least the last owner confirms one relationship.
            assertTrue(created >= 1);
            assertEquals(1, mongo.getCollection("follows").countDocuments());
            assertEquals(1, adapter.count(follow.followerId(), FollowDirection.FOLLOWING));
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void httpRetriesPreserveRelationshipAndUnfollowPreservesOtherMembers() throws Exception {
        Follow follow = relationship();
        profiles.createIfAbsent(follow.followerId(), Handle.of(follow.followerId(), null), new Nickname("First"));
        profiles.createIfAbsent(follow.followingId(), Handle.of(follow.followingId(), null), new Nickname("Second"));
        var profileSnapshot = mongo.getCollection("profiles").find().into(new ArrayList<>());
        String path = "/api/members/" + follow.followerId() + "/following/" + follow.followingId();
        String token = token(follow.followerId(), SECRET, "member-service", Instant.now().plusSeconds(60));
        mvc.perform(put(path).servletPath(path).header("X-Internal-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.following").value(true));
        Document original = mongo.getCollection("follows").find().first();
        mvc.perform(put(path).servletPath(path).header("X-Internal-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.following").value(true));
        assertEquals(List.of(original), mongo.getCollection("follows").find().into(new ArrayList<>()));
        Follow reverse = new Follow(follow.followingId(), follow.followerId(), follow.createdAt());
        Follow other = new Follow(UUID.randomUUID(), follow.followingId(), follow.createdAt());
        create(reverse);
        create(other);
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete(path).servletPath(path).header("X-Internal-Token", token)
                            .header("X-Account-Id", other.followerId()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.following").value(false));
        }
        assertEquals(2, mongo.getCollection("follows").countDocuments());
        assertFalse(create(reverse));
        assertFalse(create(other));
        assertEquals(profileSnapshot, mongo.getCollection("profiles").find().into(new ArrayList<>()));
    }

    @Test
    void withdrawalHidesProfileClearsBothDirectionsAndIsSafeToRetry() throws Exception {
        UUID withdrawn = UUID.randomUUID();
        UUID friend = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        profiles.createIfAbsent(withdrawn, Handle.of(withdrawn, null), new Nickname("Leaving"));
        profiles.createIfAbsent(friend, Handle.of(friend, null), new Nickname("Friend"));
        profiles.createIfAbsent(stranger, Handle.of(stranger, null), new Nickname("Stranger"));
        Instant now = Instant.now();
        create(new Follow(withdrawn, friend, now));
        create(new Follow(friend, withdrawn, now));
        create(new Follow(friend, stranger, now));
        var withdrawals = new WithdrawalService(profiles, adapter, outbox, transactions);

        withdrawals.withdraw(withdrawn);
        withdrawals.withdraw(withdrawn);

        Document tombstone = mongo.getCollection("profiles").find(new Document("_id", withdrawn.toString())).first();
        assertNotNull(tombstone);
        var fields = new HashSet<>(tombstone.keySet());
        fields.remove("_class");
        assertEquals(java.util.Set.of("_id", "nicknameKey", "withdrawnAt"), fields);
        assertTrue(profiles.find(withdrawn).isEmpty());
        assertTrue(profiles.findAll(List.of(withdrawn, friend)).stream().noneMatch(p -> p.accountId().equals(withdrawn)));
        assertEquals(1, mongo.getCollection("follows").countDocuments());
        assertEquals(0, adapter.count(friend, FollowDirection.FOLLOWERS));
        assertEquals(1, adapter.count(friend, FollowDirection.FOLLOWING));
        // The nickname is released, but the withdrawn UUID cannot be recreated or followed again.
        assertTrue(profiles.createIfAbsent(UUID.randomUUID(), Handle.of(UUID.randomUUID(), null), new Nickname("Leaving")));
        assertFalse(profiles.createIfAbsent(withdrawn, Handle.of(withdrawn, null), new Nickname("Again")));
        assertTrue(profiles.find(withdrawn).isEmpty());
        String path = "/api/members/" + friend + "/following/" + withdrawn;
        mvc.perform(put(path).servletPath(path)
                        .header("X-Internal-Token", token(friend, SECRET, "member-service", now.plusSeconds(60))))
                .andExpect(status().isNotFound());
        assertEquals(1, mongo.getCollection("follows").countDocuments());
    }

    @Test
    void lateFollowAfterWithdrawalStaysInvisibleAndExpiresWhenRecheckAndCleanupFail() throws Exception {
        UUID follower = UUID.randomUUID();
        UUID withdrawn = UUID.randomUUID();
        profiles.createIfAbsent(follower, Handle.of(follower, null), new Nickname("Stayer"));
        profiles.createIfAbsent(withdrawn, Handle.of(withdrawn, null), new Nickname("Leaving"));
        Profile beforeWithdrawal = profiles.find(withdrawn).orElseThrow();
        // 1. Withdrawal completes and Auth receives 204, so it will not retry.
        new WithdrawalService(profiles, adapter, outbox, transactions).withdraw(withdrawn);
        // 2. A follow that passed its first check before the withdrawal inserts late,
        // 3. then both the recheck and the pending cleanup fail during an outage.
        ProfileStorePort lookups = spy(profiles);
        doReturn(Optional.of(beforeWithdrawal))
                .doThrow(new ProfileException(ProfileException.Reason.SERVICE_UNAVAILABLE))
                .when(lookups).find(withdrawn);
        // The withdrawal already released the handle; the request resolved it before that.
        doReturn(Optional.of(beforeWithdrawal)).when(lookups).findByHandle(handleOf(withdrawn));
        FollowStorePort store = spy(adapter);
        doThrow(new FollowException(FollowException.Reason.SERVICE_UNAVAILABLE))
                .when(store).deletePending(eq(follower), eq(withdrawn), any());
        Instant now = Instant.now();
        var service = new FollowService(store, lookups, outbox, transactions);
        assertThrows(ProfileException.class,
                () -> service.follow(follower, handleOf(follower), handleOf(withdrawn)));

        // 4. After recovery the pair is invisible and carries the TTL expiry, so Mongo removes it without retries.
        Document pending = mongo.getCollection("follows").find().first();
        assertNotNull(pending);
        assertEquals(pending.getDate("createdAt").toInstant().plus(MongoFollowAdapter.PENDING_TTL),
                pending.getDate("pendingUntil").toInstant());
        assertEquals(0, adapter.count(follower, FollowDirection.FOLLOWING));
        assertEquals(0, adapter.count(withdrawn, FollowDirection.FOLLOWERS));
        assertTrue(adapter.find(follower, FollowDirection.FOLLOWING, 20, null).relationships().isEmpty());
        Document ttl = mongo.getCollection("follows").listIndexes().into(new ArrayList<>()).stream()
                .filter(index -> "ttl_follow_pending".equals(index.getString("name"))).findFirst().orElseThrow();
        assertEquals(new Document("pendingUntil", 1), ttl.get("key", Document.class));
        assertEquals(0, ((Number) ttl.get("expireAfterSeconds")).intValue());
        // A retried follow is still rejected and cannot confirm the pending pair.
        String path = "/api/members/" + follower + "/following/" + withdrawn;
        mvc.perform(put(path).servletPath(path)
                        .header("X-Internal-Token", token(follower, SECRET, "member-service", now.plusSeconds(60))))
                .andExpect(status().isNotFound());
        assertEquals(0, adapter.count(withdrawn, FollowDirection.FOLLOWERS));
    }

    @Test
    void pendingPairIsHiddenUntilConfirmedAndOnlyItsOwnerCanConfirmOrRemoveIt() {
        Follow follow = relationship();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        assertTrue(adapter.createPending(follow, first));
        assertEquals(0, adapter.count(follow.followerId(), FollowDirection.FOLLOWING));
        // A later request takes over the pending pair; the earlier owner can no longer confirm or remove it.
        assertTrue(adapter.createPending(follow, second));
        assertFalse(adapter.confirm(follow.followerId(), follow.followingId(), first));
        adapter.deletePending(follow.followerId(), follow.followingId(), first);
        assertEquals(1, mongo.getCollection("follows").countDocuments());
        adapter.deletePending(follow.followerId(), follow.followingId(), second);
        assertEquals(0, mongo.getCollection("follows").countDocuments());
        assertFalse(adapter.confirm(follow.followerId(), follow.followingId(), second));
        assertTrue(create(follow));
        UUID late = UUID.randomUUID();
        adapter.deletePending(follow.followerId(), follow.followingId(), late);
        assertFalse(adapter.createPending(follow, late));
        assertEquals(1, adapter.count(follow.followerId(), FollowDirection.FOLLOWING));
        var stored = mongo.getCollection("follows").find().first();
        assertFalse(stored.containsKey("pendingUntil"));
        assertFalse(stored.containsKey("pendingToken"));
    }

    @Test
    void staleRequestCannotConfirmPendingPairRecreatedAfterWithdrawal() throws Exception {
        UUID follower = UUID.randomUUID();
        UUID withdrawn = UUID.randomUUID();
        profiles.createIfAbsent(follower, Handle.of(follower, null), new Nickname("Stayer"));
        profiles.createIfAbsent(withdrawn, Handle.of(withdrawn, null), new Nickname("Leaving"));
        Follow lateFollow = new Follow(follower, withdrawn, Instant.now());
        UUID requestB = UUID.randomUUID();
        FollowStorePort storeA = spy(adapter);
        // 1. Request A has inserted and rechecked its pending pair, and pauses before confirming.
        doAnswer(confirmation -> {
            // Other requests run on their own threads, outside the transaction A's confirmation joins.
            CompletableFuture.runAsync(() -> {
                // 2. Withdrawal writes the tombstone, removes A's pending pair and returns 204.
                new WithdrawalService(profiles, adapter, outbox, transactions).withdraw(withdrawn);
                // 3. Request B, which passed its first check before the withdrawal, inserts a new pending pair.
                assertTrue(adapter.createPending(lateFollow, requestB));
            }).join();
            return confirmation.callRealMethod();
        }).when(storeA).confirm(eq(follower), eq(withdrawn), any());

        // 4. A tries to confirm with its own token and must not confirm B's pair.
        var exception = assertThrows(FollowException.class,
                () -> new FollowService(storeA, profiles, outbox, transactions)
                        .follow(follower, handleOf(follower), handleOf(withdrawn)));
        assertEquals(FollowException.Reason.SERVICE_UNAVAILABLE, exception.reason());
        assertEquals(0, adapter.count(withdrawn, FollowDirection.FOLLOWERS));
        assertEquals(0, adapter.count(follower, FollowDirection.FOLLOWING));
        Document pending = mongo.getCollection("follows").find().first();
        assertNotNull(pending);
        assertEquals(requestB.toString(), pending.getString("pendingToken"));
        assertNotNull(pending.getDate("pendingUntil"));

        // 5. B's recheck sees the tombstone and removes its own pending pair.
        adapter.deletePending(follower, withdrawn, requestB);
        assertEquals(0, mongo.getCollection("follows").countDocuments());
        String path = "/api/members/" + follower + "/following/" + withdrawn;
        mvc.perform(put(path).servletPath(path).header("X-Internal-Token",
                        token(follower, SECRET, "member-service", Instant.now().plusSeconds(60))))
                .andExpect(status().isNotFound());
    }

    @Test
    void withdrawalWithoutProfileLeavesTombstoneThatBlocksLateCreation() {
        UUID accountId = UUID.randomUUID();
        new WithdrawalService(profiles, adapter, outbox, transactions).withdraw(accountId);
        assertFalse(profiles.createIfAbsent(accountId, Handle.of(accountId, null), new Nickname("Late")));
        assertTrue(profiles.find(accountId).isEmpty());
        assertFalse(profiles.nicknameExists(new Nickname("Late")));
    }

    @Test
    void rejectedHttpRequestsPreserveRelationshipsAndProfiles() throws Exception {
        Follow follow = relationship();
        profiles.createIfAbsent(follow.followerId(), Handle.of(follow.followerId(), null), new Nickname("First"));
        profiles.createIfAbsent(follow.followingId(), Handle.of(follow.followingId(), null), new Nickname("Second"));
        create(follow);
        var relationshipSnapshot = mongo.getCollection("follows").find().into(new ArrayList<>());
        var profileSnapshot = mongo.getCollection("profiles").find().into(new ArrayList<>());
        String path = "/api/members/" + follow.followerId() + "/following/" + follow.followingId();
        Instant expiry = Instant.now().plusSeconds(60);
        for (String invalid : new String[] {
                token(follow.followerId(), "wrong-test-secret-for-hmac-32-bytes", "member-service", expiry),
                token(follow.followerId(), SECRET, "board-service", expiry),
                token(follow.followerId(), SECRET, "member-service", Instant.now().minusSeconds(60))}) {
            for (var request : new MockHttpServletRequestBuilder[] {put(path), delete(path)}) {
                mvc.perform(request.servletPath(path).header("X-Internal-Token", invalid))
                        .andExpect(status().isUnauthorized());
            }
        }
        for (var request : new MockHttpServletRequestBuilder[] {put(path), delete(path)}) {
            mvc.perform(request.servletPath(path).header("X-Account-Id", follow.followerId()))
                    .andExpect(status().isUnauthorized());
        }
        String valid = token(follow.followerId(), SECRET, "member-service", expiry);
        String self = "/api/members/" + follow.followerId() + "/following/" + follow.followerId();
        mvc.perform(put(self).servletPath(self).header("X-Internal-Token", valid))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("SELF_FOLLOW"));
        String missing = "/api/members/" + follow.followerId() + "/following/" + UUID.randomUUID();
        mvc.perform(put(missing).servletPath(missing).header("X-Internal-Token", valid))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("MEMBER_NOT_FOUND"));
        // Another member's valid token cannot act through this member's handle.
        for (var request : new MockHttpServletRequestBuilder[] {put(path), delete(path)}) {
            mvc.perform(request.servletPath(path).header("X-Internal-Token",
                            token(follow.followingId(), SECRET, "member-service", expiry)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
        }
        assertEquals(relationshipSnapshot, mongo.getCollection("follows").find().into(new ArrayList<>()));
        assertEquals(profileSnapshot, mongo.getCollection("profiles").find().into(new ArrayList<>()));
    }

    @Test
    void bothListDirectionsUseOrderedIndexesWithoutCollectionScanOrInMemorySort() {
        UUID memberId = UUID.randomUUID();
        List<Document> documents = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            Date createdAt = Date.from(Instant.parse("2026-12-07T00:00:00Z").plusSeconds(i));
            documents.add(new Document("followerId", memberId.toString())
                    .append("followingId", UUID.randomUUID().toString()).append("createdAt", createdAt));
            documents.add(new Document("followerId", UUID.randomUUID().toString())
                    .append("followingId", memberId.toString()).append("createdAt", createdAt));
        }
        mongo.getCollection("follows").insertMany(documents);
        for (String field : new String[] {"followerId", "followingId"}) {
            Document explanation = mongo.getCollection("follows").find(new Document(field, memberId.toString()))
                    .sort(new Document("createdAt", -1).append("_id", -1)).limit(3)
                    .explain(ExplainVerbosity.EXECUTION_STATS);
            String plan = explanation.get("queryPlanner", Document.class).get("winningPlan", Document.class).toJson();
            assertTrue(plan.contains(field.equals("followerId")
                    ? "ix_follow_following_page" : "ix_follow_followers_page"), plan);
            assertFalse(plan.contains("\"stage\": \"COLLSCAN\""), plan);
            assertFalse(plan.contains("\"stage\": \"SORT\""), plan);
            Document statistics = explanation.get("executionStats", Document.class);
            assertEquals(3, statistics.getInteger("nReturned"));
            assertEquals(3, statistics.getInteger("totalDocsExamined"));
        }
    }

    @Test
    void paginatesBothDirectionsWithoutDuplicatesOrGapsAtEqualTimestamps() {
        UUID owner = UUID.randomUUID();
        for (FollowDirection direction : FollowDirection.values()) {
            List<UUID> expected = new ArrayList<>();
            for (int i = 1; i <= 7; i++) {
                UUID peer = UUID.randomUUID();
                expected.add(0, peer);
                mongo.getCollection("follows").insertOne(new Document("_id", new ObjectId(String.format("%024x",
                                direction == FollowDirection.FOLLOWERS ? i : i + 10)))
                        .append("followerId", (direction == FollowDirection.FOLLOWERS ? peer : owner).toString())
                        .append("followingId", (direction == FollowDirection.FOLLOWERS ? owner : peer).toString())
                        .append("createdAt", Date.from(Instant.EPOCH.plusSeconds(i / 3))));
            }
            List<UUID> actual = new ArrayList<>();
            String cursor = null;
            int pages = 0;
            do {
                var page = adapter.find(owner, direction, 2, cursor);
                assertTrue(page.relationships().size() <= 2);
                for (Follow follow : page.relationships()) {
                    actual.add(direction == FollowDirection.FOLLOWERS ? follow.followerId() : follow.followingId());
                }
                cursor = page.nextCursor();
                assertTrue(++pages <= 4, "Pagination must terminate");
            } while (cursor != null);
            assertEquals(expected, actual);
            assertEquals(7, new HashSet<>(actual).size());
            assertEquals(7, adapter.count(owner, direction));
            assertEquals(4, pages);
            assertEquals(7, adapter.find(owner, direction, 100, null).relationships().size());
            assertEquals(null, adapter.find(owner, direction, 7, null).nextCursor());
        }
        assertTrue(adapter.find(UUID.randomUUID(), FollowDirection.FOLLOWERS, 20, null).relationships().isEmpty());
    }

    @Test
    void rejectsMalformedCursorInsteadOfReadingFirstPage() {
        for (String cursor : new String[] {"", "%invalid", "x".repeat(129),
                Base64.getUrlEncoder().encodeToString(
                        "invalid:000000000000000000000001".getBytes(StandardCharsets.US_ASCII)),
                Base64.getUrlEncoder().encodeToString("0:bad-id".getBytes(StandardCharsets.US_ASCII))}) {
            var exception = assertThrows(FollowException.class,
                    () -> adapter.find(UUID.randomUUID(), FollowDirection.FOLLOWERS, 20, cursor));
            assertEquals(FollowException.Reason.INVALID_CURSOR, exception.reason());
        }
    }

    @Test
    void httpReadsAnotherMembersListsWithProfilesCountsAndValidatedPagination() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID peer = UUID.randomUUID();
        profiles.createIfAbsent(owner, Handle.of(owner, null), new Nickname("Owner"));
        profiles.createIfAbsent(peer, Handle.of(peer, null), new Nickname("Peer"));
        mongo.getCollection("profiles").updateOne(new Document("_id", peer.toString()),
                new Document("$set", new Document("profileMedia", new Document("mediaId", UUID.randomUUID().toString())
                        .append("fileName", "peer.png").append("contentType", "image/png").append("fileSize", 10L)
                        .append("fileUrl", "https://example.com/peer.png"))));
        create(new Follow(owner, peer, Instant.EPOCH));
        create(new Follow(peer, owner, Instant.EPOCH));
        String prefix = "/api/members/" + owner;
        String valid = token(UUID.randomUUID(), SECRET, "member-service", Instant.now().plusSeconds(60));
        for (String suffix : new String[] {"/followers", "/following"}) {
            String path = prefix + suffix;
            mvc.perform(get(path).servletPath(path).header("X-Internal-Token", valid))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.items[0].accountId").value(peer.toString()))
                    .andExpect(jsonPath("$.data.items[0].handle").value(peer.toString()))
                    .andExpect(jsonPath("$.data.items[0].nickname").value("Peer"))
                    .andExpect(jsonPath("$.data.items[0].profileImageUrl").value("https://example.com/peer.png"))
                    .andExpect(jsonPath("$.data.items[0].createdAt").value("1970-01-01T00:00:00Z"))
                    .andExpect(jsonPath("$.data.nextCursor").isEmpty());
            mvc.perform(get(path).servletPath(path).header("X-Internal-Token", valid).param("limit", "0"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("INVALID_PAGE_SIZE"));
            mvc.perform(get(path).servletPath(path).header("X-Internal-Token", valid).param("cursor", "bad"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));
        }
        String counts = prefix + "/follow-counts";
        mvc.perform(get(counts).servletPath(counts).header("X-Internal-Token", valid))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.followersCount").value(1))
                .andExpect(jsonPath("$.data.followingCount").value(1));
        assertEquals(2, mongo.getCollection("follows").countDocuments());
        assertEquals(2, mongo.getCollection("profiles").countDocuments());
    }

    private static String token(UUID subject, String secret, String audience, Instant expiry) {
        return Jwts.builder().issuer("gateway").audience().add(audience).and().subject(subject.toString())
                .expiration(Date.from(expiry))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private boolean create(Follow follow) {
        UUID token = UUID.randomUUID();
        boolean created = adapter.createPending(follow, token);
        // An already confirmed pair is preserved and has no pending generation to confirm.
        assertEquals(created, adapter.confirm(follow.followerId(), follow.followingId(), token));
        return created;
    }

    @Test
    void recordsOneEventPerActualChangeInStorageOrder() {
        UUID follower = UUID.randomUUID();
        UUID following = UUID.randomUUID();
        profiles.createIfAbsent(follower, Handle.of(follower, null), new Nickname("Writer"));
        profiles.createIfAbsent(following, Handle.of(following, null), new Nickname("Reader"));
        var follows = new FollowService(adapter, profiles, outbox, transactions);
        var withdrawals = new WithdrawalService(profiles, adapter, outbox, transactions);

        Handle mine = handleOf(follower);
        Handle target = handleOf(following);
        assertTrue(follows.follow(follower, mine, target));
        assertFalse(follows.follow(follower, mine, target));
        assertTrue(follows.unfollow(follower, mine, target));
        assertFalse(follows.unfollow(follower, mine, target));
        withdrawals.withdraw(following);
        withdrawals.withdraw(following);

        var events = outbox.findUnpublished(10, Set.of());
        assertEquals(List.of("member.follow.followed", "member.follow.unfollowed"), events.stream()
                .filter(event -> event.aggregateUuid().equals(follower)).map(OutboxEvent::eventType).toList());
        assertEquals(List.of("member.profile.withdrawn"), events.stream()
                .filter(event -> event.aggregateUuid().equals(following)).map(OutboxEvent::eventType).toList());
    }

    @Test
    void outboxFailureRollsBackTheStateChange() {
        UUID follower = UUID.randomUUID();
        UUID following = UUID.randomUUID();
        profiles.createIfAbsent(follower, Handle.of(follower, null), new Nickname("Writer"));
        profiles.createIfAbsent(following, Handle.of(following, null), new Nickname("Reader"));
        UUID token = UUID.randomUUID();
        adapter.createPending(new Follow(follower, following, Instant.now()), token);
        assertTrue(adapter.confirm(follower, following, token));
        OutboxStorePort failingOutbox = spy(outbox);
        doThrow(new IllegalStateException("outbox down")).when(failingOutbox).append(any());

        assertThrows(IllegalStateException.class,
                () -> new FollowService(adapter, profiles, failingOutbox, transactions)
                        .unfollow(follower, handleOf(follower), handleOf(following)));
        assertEquals(1, adapter.count(follower, FollowDirection.FOLLOWING));
        assertThrows(IllegalStateException.class,
                () -> new WithdrawalService(profiles, adapter, failingOutbox, transactions).withdraw(following));
        assertTrue(profiles.find(following).isPresent());
        assertEquals(0, mongo.getCollection("outbox").countDocuments());
    }

    private static Follow relationship() {
        return new Follow(UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-12-07T00:00:00Z"));
    }

    private static Handle handleOf(UUID accountId) {
        return new Handle(accountId.toString());
    }
}
