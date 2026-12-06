package com.kjh.member.follow.adapter.out.mongo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kjh.member.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.member.follow.adapter.in.web.FollowController;
import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.service.FollowService;
import com.kjh.member.profile.adapter.out.mongo.MongoProfileAdapter;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.security.InternalTokenFilter;
import com.kjh.member.security.InternalTokenVerifier;
import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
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
        mvc = MockMvcBuilders.standaloneSetup(new FollowController(new FollowService(adapter, profiles)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new InternalTokenFilter(new InternalTokenVerifier(SECRET), JsonMapper.builder().build()))
                .build();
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

    @Test
    void httpRetriesPreserveRelationshipAndUnfollowPreservesOtherMembers() throws Exception {
        Follow follow = relationship();
        profiles.createIfAbsent(follow.followerId(), new Nickname("First"));
        profiles.createIfAbsent(follow.followingId(), new Nickname("Second"));
        var profileSnapshot = mongo.getCollection("profiles").find().into(new ArrayList<>());
        String path = "/api/members/me/following/" + follow.followingId();
        String token = token(follow.followerId(), SECRET, "member-service", Instant.now().plusSeconds(60));
        mvc.perform(post(path).servletPath(path).header("X-Internal-Token", token))
                .andExpect(status().isNoContent());
        Document original = mongo.getCollection("follows").find().first();
        mvc.perform(post(path).servletPath(path).header("X-Internal-Token", token))
                .andExpect(status().isNoContent());
        assertEquals(List.of(original), mongo.getCollection("follows").find().into(new ArrayList<>()));
        Follow reverse = new Follow(follow.followingId(), follow.followerId(), follow.createdAt());
        Follow other = new Follow(UUID.randomUUID(), follow.followingId(), follow.createdAt());
        adapter.createIfAbsent(reverse);
        adapter.createIfAbsent(other);
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete(path).servletPath(path).header("X-Internal-Token", token)
                            .header("X-Account-Id", other.followerId()))
                    .andExpect(status().isNoContent());
        }
        assertEquals(2, mongo.getCollection("follows").countDocuments());
        assertFalse(adapter.createIfAbsent(reverse));
        assertFalse(adapter.createIfAbsent(other));
        assertEquals(profileSnapshot, mongo.getCollection("profiles").find().into(new ArrayList<>()));
    }

    @Test
    void rejectedHttpRequestsPreserveRelationshipsAndProfiles() throws Exception {
        Follow follow = relationship();
        profiles.createIfAbsent(follow.followerId(), new Nickname("First"));
        profiles.createIfAbsent(follow.followingId(), new Nickname("Second"));
        adapter.createIfAbsent(follow);
        var relationshipSnapshot = mongo.getCollection("follows").find().into(new ArrayList<>());
        var profileSnapshot = mongo.getCollection("profiles").find().into(new ArrayList<>());
        String path = "/api/members/me/following/" + follow.followingId();
        Instant expiry = Instant.now().plusSeconds(60);
        for (String invalid : new String[] {
                token(follow.followerId(), "wrong-test-secret-for-hmac-32-bytes", "member-service", expiry),
                token(follow.followerId(), SECRET, "board-service", expiry),
                token(follow.followerId(), SECRET, "member-service", Instant.now().minusSeconds(60))}) {
            for (var request : new MockHttpServletRequestBuilder[] {post(path), delete(path)}) {
                mvc.perform(request.servletPath(path).header("X-Internal-Token", invalid))
                        .andExpect(status().isUnauthorized());
            }
        }
        for (var request : new MockHttpServletRequestBuilder[] {post(path), delete(path)}) {
            mvc.perform(request.servletPath(path).header("X-Account-Id", follow.followerId()))
                    .andExpect(status().isUnauthorized());
        }
        String valid = token(follow.followerId(), SECRET, "member-service", expiry);
        String self = "/api/members/me/following/" + follow.followerId();
        mvc.perform(post(self).servletPath(self).header("X-Internal-Token", valid))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("SELF_FOLLOW"));
        String missing = "/api/members/me/following/" + UUID.randomUUID();
        mvc.perform(post(missing).servletPath(missing).header("X-Internal-Token", valid))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("MEMBER_NOT_FOUND"));
        mvc.perform(post(path).servletPath(path).header("X-Internal-Token",
                        token(UUID.randomUUID(), SECRET, "member-service", expiry)))
                .andExpect(status().isNotFound());
        assertEquals(relationshipSnapshot, mongo.getCollection("follows").find().into(new ArrayList<>()));
        assertEquals(profileSnapshot, mongo.getCollection("profiles").find().into(new ArrayList<>()));
    }

    private static String token(UUID subject, String secret, String audience, Instant expiry) {
        return Jwts.builder().issuer("gateway").audience().add(audience).and().subject(subject.toString())
                .expiration(Date.from(expiry))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private static Follow relationship() {
        return new Follow(UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-12-07T00:00:00Z"));
    }
}
