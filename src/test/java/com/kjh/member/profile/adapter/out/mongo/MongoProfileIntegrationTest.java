package com.kjh.member.profile.adapter.out.mongo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kjh.member.common.StoreTransactions;
import com.kjh.member.outbox.adapter.out.mongo.MongoOutboxAdapter;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.member.profile.adapter.in.web.ProfileController;
import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.MemberStatus;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.domain.model.ProfileMedia;
import com.kjh.member.profile.application.port.out.ProfileMediaPort;
import com.kjh.member.profile.application.domain.service.ProfileService;
import com.kjh.member.security.InternalTokenFilter;
import com.kjh.member.security.InternalTokenVerifier;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

@EnabledIfEnvironmentVariable(named = "MEMBER_MONGO_TEST_URI", matches = ".+")
class MongoProfileIntegrationTest {

    private static final String SECRET = "member-test-secret-for-hmac-32-bytes";
    // Stands in for the media service: every requested photo links successfully.
    private static final ProfileMediaPort MEDIA = new ProfileMediaPort() {
        @Override
        public ProfileMedia link(UUID accountId, UUID mediaId) {
            return photo(mediaId);
        }

        @Override
        public UUID attachmentId(UUID accountId, UUID mediaId) {
            return photo(mediaId).attachmentId();
        }
    };
    private static MongoClient client;
    private static MongoTemplate mongo;
    private static MongoProfileAdapter adapter;
    private static MongoOutboxAdapter outbox;
    private MockMvc mvc;

    @BeforeAll
    static void connect() {
        client = MongoClients.create(System.getenv("MEMBER_MONGO_TEST_URI"));
        // Use a fresh database so no application or existing test-account data is changed.
        mongo = new MongoTemplate(client, "member_it_" + UUID.randomUUID().toString().replace("-", ""));
        adapter = new MongoProfileAdapter(mongo);
        adapter.afterPropertiesSet();
        outbox = new MongoOutboxAdapter(mongo);
        outbox.afterPropertiesSet();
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
    void setUp() {
        mongo.getCollection("profiles").deleteMany(new Document());
        mongo.getCollection("outbox").deleteMany(new Document());
        var service = new ProfileService(
                adapter, MEDIA, outbox, new StoreTransactions(mongo.getMongoDatabaseFactory()));
        mvc = MockMvcBuilders.standaloneSetup(new ProfileController(service, service, accountId -> {
                    throw new UnsupportedOperationException();
                }, service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new InternalTokenFilter(new InternalTokenVerifier(SECRET), JsonMapper.builder().build()))
                .build();
    }

    @Test
    void statusDistinguishesActiveWithdrawnAndMissingMembers() {
        UUID active = UUID.randomUUID();
        UUID withdrawn = UUID.randomUUID();
        UUID tombstoneOnly = UUID.randomUUID();
        adapter.createIfAbsent(active, Handle.of(active, null), new Nickname("Hello"));
        adapter.createIfAbsent(withdrawn, Handle.of(withdrawn, null), new Nickname("Other"));
        adapter.withdraw(withdrawn, java.time.Instant.parse("2026-12-11T00:00:00Z"));
        adapter.withdraw(tombstoneOnly, java.time.Instant.parse("2026-12-11T00:00:00Z"));
        assertEquals(java.util.Optional.of(MemberStatus.ACTIVE), adapter.findStatus(active));
        assertEquals(java.util.Optional.of(MemberStatus.WITHDRAWN), adapter.findStatus(withdrawn));
        assertEquals(java.util.Optional.of(MemberStatus.WITHDRAWN), adapter.findStatus(tombstoneOnly));
        assertTrue(adapter.findStatus(UUID.randomUUID()).isEmpty());
    }

    @Test
    void batchLookupReturnsOnlyRequestedExistingProfilesAndAcceptsEmptyInput() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        adapter.createIfAbsent(first, Handle.of(first, null), new Nickname("Hello"));
        adapter.createIfAbsent(second, Handle.of(second, null), new Nickname("Other"));
        var result = adapter.findAll(List.of(second, UUID.randomUUID(), first));
        assertEquals(java.util.Set.of(new Profile(first, first.toString(), "Hello", null, null),
                new Profile(second, second.toString(), "Other", null, null)), new java.util.HashSet<>(result));
        assertTrue(adapter.findAll(List.of()).isEmpty());
    }

    @Test
    void preservesExistingProfileOnRetryWithAnotherOrConflictingNickname() {
        UUID id = UUID.randomUUID();
        assertTrue(adapter.createIfAbsent(id, Handle.of(id, null), new Nickname("Hello")));
        assertTrue(adapter.createIfAbsent(UUID.randomUUID(), Handle.of(UUID.randomUUID(), null), new Nickname("Other")));
        adapter.update(id, new ProfileChanges(null, true, "keep", false, null), null);
        assertFalse(adapter.createIfAbsent(id, Handle.of(id, null), new Nickname("Other")));
        assertEquals(new Profile(id, id.toString(), "Hello", "keep", null), adapter.find(id).orElseThrow());
    }

    @Test
    void enforcesCaseInsensitiveUniquenessAndAtomicPatch() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        adapter.createIfAbsent(first, Handle.of(first, null), new Nickname("Hello"));
        adapter.createIfAbsent(second, Handle.of(second, null), new Nickname("Other"));
        assertTrue(adapter.nicknameExists(new Nickname("hELLo")));
        ProfileException createConflict = assertThrows(ProfileException.class,
                () -> adapter.createIfAbsent(UUID.randomUUID(), Handle.of(UUID.randomUUID(), null), new Nickname("HELLO")));
        assertEquals(ProfileException.Reason.NICKNAME_ALREADY_EXISTS, createConflict.reason());
        ProfileException updateConflict = assertThrows(ProfileException.class,
                () -> adapter.update(second,
                        new ProfileChanges(new Nickname("hello"), true, "must not save", true, null), null));
        assertEquals(ProfileException.Reason.NICKNAME_ALREADY_EXISTS, updateConflict.reason());
        assertEquals(new Profile(second, second.toString(), "Other", null, null), adapter.find(second).orElseThrow());
        assertEquals("HELLO", adapter.update(first,
                new ProfileChanges(new Nickname("HELLO"), false, null, false, null), null).orElseThrow().nickname());
    }

    @Test
    void storesHandleAndRejectsCaseInsensitiveDuplicate() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        adapter.createIfAbsent(first, Handle.of(first, "Caregiver01"), new Nickname("Hello"));
        assertEquals("Caregiver01", adapter.find(first).orElseThrow().handle());
        ProfileException conflict = assertThrows(ProfileException.class,
                () -> adapter.createIfAbsent(second, Handle.of(second, "caregiver01"), new Nickname("Other")));
        assertEquals(ProfileException.Reason.HANDLE_ALREADY_EXISTS, conflict.reason());
        assertTrue(adapter.find(second).isEmpty());
    }

    @Test
    void withdrawalReleasesHandleAndTombstonesWithoutHandleCoexist() {
        UUID leaving = UUID.randomUUID();
        UUID joining = UUID.randomUUID();
        adapter.createIfAbsent(leaving, Handle.of(leaving, "caregiver01"), new Nickname("Hello"));
        adapter.withdraw(leaving, java.time.Instant.parse("2026-12-13T00:00:00Z"));
        adapter.withdraw(UUID.randomUUID(), java.time.Instant.parse("2026-12-13T00:00:00Z"));
        Document tombstone = mongo.getCollection("profiles").find(new Document("_id", leaving.toString())).first();
        assertFalse(tombstone.containsKey("handle") || tombstone.containsKey("handleKey"));
        assertTrue(adapter.createIfAbsent(joining, Handle.of(joining, "CAREGIVER01"), new Nickname("Other")));
        assertEquals("CAREGIVER01", adapter.find(joining).orElseThrow().handle());
        assertEquals(joining, adapter.findByHandle(new Handle("caregiver01")).orElseThrow().accountId());
    }

    @Test
    void findsByHandleIgnoringCaseAndSkipsWithdrawnMembers() {
        UUID member = UUID.randomUUID();
        UUID social = UUID.randomUUID();
        adapter.createIfAbsent(member, Handle.of(member, "Caregiver01"), new Nickname("Hello"));
        adapter.createIfAbsent(social, Handle.of(social, null), new Nickname("Other"));
        assertEquals(member, adapter.findByHandle(new Handle("cAREGIVER01")).orElseThrow().accountId());
        assertEquals(social, adapter.findByHandle(new Handle(social.toString().toUpperCase()))
                .orElseThrow().accountId());
        assertTrue(adapter.findByHandle(new Handle("nobody01")).isEmpty());
        adapter.withdraw(member, java.time.Instant.parse("2026-12-13T00:00:00Z"));
        assertTrue(adapter.findByHandle(new Handle("caregiver01")).isEmpty());
    }

    @Test
    void updatesOnlyIncludedFieldsAndAllowsNullReset() {
        UUID id = UUID.randomUUID();
        adapter.createIfAbsent(id, Handle.of(id, null), new Nickname("Hello"));
        UUID mediaId = UUID.randomUUID();
        adapter.update(id, new ProfileChanges(null, false, null, true, mediaId), photo(mediaId));
        Profile changed = adapter.update(id, new ProfileChanges(null, true, "hello", false, null), null).orElseThrow();
        assertEquals(photo(mediaId), changed.profileMedia());
        assertEquals(photo(mediaId), adapter.find(id).orElseThrow().profileMedia());
        assertEquals("Hello", changed.nickname());
        assertEquals("hello", changed.statusMessage());
        assertEquals(new Profile(id, id.toString(), "Hello", null, null),
                adapter.update(id, new ProfileChanges(null, true, null, true, null), null).orElseThrow());
        assertTrue(adapter.update(UUID.randomUUID(),
                new ProfileChanges(null, true, "hello", false, null), null).isEmpty());
    }

    @Test
    void concurrentCreationHasOneWinnerForSameUuidAndNickname() throws Exception {
        UUID id = UUID.randomUUID();
        var executor = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Boolean>> retries = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                retries.add(() -> adapter.createIfAbsent(id, Handle.of(id, null), new Nickname("RaceName")));
            }
            int created = 0;
            for (var result : executor.invokeAll(retries)) {
                if (result.get()) {
                    created++;
                }
            }
            assertEquals(1, created);
            List<Callable<Boolean>> contenders = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                contenders.add(() -> {
                    try {
                        return adapter.createIfAbsent(UUID.randomUUID(), Handle.of(UUID.randomUUID(), null), new Nickname("Unique"));
                    } catch (ProfileException exception) {
                        assertEquals(ProfileException.Reason.NICKNAME_ALREADY_EXISTS, exception.reason());
                        return false;
                    }
                });
            }
            created = 0;
            for (var result : executor.invokeAll(contenders)) {
                if (result.get()) {
                    created++;
                }
            }
            assertEquals(1, created);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentDisjointPatchesPreserveBothChanges() throws Exception {
        UUID id = UUID.randomUUID();
        adapter.createIfAbsent(id, Handle.of(id, null), new Nickname("Hello"));
        var executor = Executors.newFixedThreadPool(2);
        try {
            var results = executor.invokeAll(List.<Callable<Profile>>of(
                    () -> adapter.update(id,
                            new ProfileChanges(new Nickname("Changed"), false, null, false, null), null).orElseThrow(),
                    () -> adapter.update(id, new ProfileChanges(null, true, "hello", false, null), null).orElseThrow()));
            for (var result : results) {
                result.get();
            }
            assertEquals(new Profile(id, id.toString(), "Changed", "hello", null), adapter.find(id).orElseThrow());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentServicePatchesAllSucceedAndRecordOnlyRealChanges() throws Exception {
        UUID id = UUID.randomUUID();
        var service = new ProfileService(
                adapter, MEDIA, outbox, new StoreTransactions(mongo.getMongoDatabaseFactory()));
        assertTrue(service.create(id, Handle.of(id, null), new Nickname("Hello")));
        assertFalse(service.create(id, Handle.of(id, null), new Nickname("Hello")));
        var executor = Executors.newFixedThreadPool(2);
        try {
            // A double-submitted PATCH conflicts inside the transaction; the retry must hide it instead of answering 503.
            List<Callable<Profile>> patches = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                String message = "status-" + i;
                patches.add(() -> service.update(id, new ProfileChanges(null, true, message, false, null)));
            }
            for (var result : executor.invokeAll(patches)) {
                result.get();
            }
        } finally {
            executor.shutdownNow();
        }
        service.update(id,
                new ProfileChanges(null, true, adapter.find(id).orElseThrow().statusMessage(), false, null));

        var types = outbox.findUnpublished(10, Set.of()).stream().map(OutboxEvent::eventType).toList();
        assertEquals("member.profile.created", types.get(0));
        assertEquals(3, types.size());
    }

    @Test
    void rejectedHttpRequestsPreserveMongoValues() throws Exception {
        UUID id = UUID.randomUUID();
        adapter.createIfAbsent(id, Handle.of(id, null), new Nickname("Hello"));
        String path = "/api/members/me";
        String body = "{\"statusMessage\":\"must not save\"}";
        mvc.perform(patch(path).servletPath(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        for (String token : new String[] {
                token(id.toString(), "member-service", "wrong-test-secret-for-hmac-32-bytes", null),
                token(id.toString(), "board-service", SECRET, null)}) {
            mvc.perform(patch(path).servletPath(path).header("X-Internal-Token", token)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(patch(path).servletPath(path)
                        .header("X-Internal-Token", token(id.toString(), "member-service", SECRET, null))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"!\",\"statusMessage\":\"must not save\"}"))
                .andExpect(status().isBadRequest());
        assertEquals(new Profile(id, id.toString(), "Hello", null, null), adapter.find(id).orElseThrow());
        String internal = "/api/internal/profiles/" + UUID.randomUUID();
        mvc.perform(post(internal).servletPath(internal)
                        .header("X-Internal-Token", token("auth-service", "member-service", SECRET, null))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Other\"}"))
                .andExpect(status().isForbidden());
        assertEquals(1, mongo.getCollection("profiles").countDocuments());
        UUID otherId = UUID.randomUUID();
        adapter.createIfAbsent(otherId, Handle.of(otherId, null), new Nickname("Other"));
        for (String target : new String[] {"/api/members/" + otherId, "/api/members/nobody01"}) {
            mvc.perform(patch(target).servletPath(target)
                            .header("X-Internal-Token", token(id.toString(), "member-service", SECRET, null))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().is(target.endsWith("nobody01") ? 404 : 403));
        }
        assertEquals(new Profile(otherId, otherId.toString(), "Other", null, null),
                adapter.find(otherId).orElseThrow());
        assertEquals(new Profile(id, id.toString(), "Hello", null, null), adapter.find(id).orElseThrow());
        mvc.perform(patch(path).servletPath(path)
                        .header("X-Internal-Token", token(id.toString(), "member-service", SECRET, null))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"statusMessage\":\"saved\"}"))
                .andExpect(status().isOk());
        assertEquals("saved", adapter.find(id).orElseThrow().statusMessage());
        String legacy = "/api/members/" + id;
        mvc.perform(patch(legacy).servletPath(legacy)
                        .header("X-Internal-Token", token(id.toString(), "member-service", SECRET, null))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"statusMessage\":\"legacy saved\"}"))
                .andExpect(status().isOk());
        assertEquals("legacy saved", adapter.find(id).orElseThrow().statusMessage());
        assertEquals(new Profile(otherId, otherId.toString(), "Other", null, null),
                adapter.find(otherId).orElseThrow());
    }

    @Test
    void linkedPhotoIsStoredAndPublishedThenClearedOnWithdrawal() throws Exception {
        UUID id = UUID.randomUUID();
        UUID mediaId = UUID.randomUUID();
        adapter.createIfAbsent(id, Handle.of(id, null), new Nickname("Hello"));
        // Profiles saved before #49 may carry the removed URL field.
        mongo.getCollection("profiles").updateOne(new Document("_id", id.toString()),
                new Document("$set", new Document("profileImageUrl", "https://example.com/old.png")));
        String path = "/api/members/me";
        mvc.perform(patch(path).servletPath(path)
                        .header("X-Internal-Token", token(id.toString(), "member-service", SECRET, null))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"profileMediaId\":\"" + mediaId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.profileMedia.fileUrl").value(photo(mediaId).fileUrl()));
        assertEquals(photo(mediaId), adapter.find(id).orElseThrow().profileMedia());
        var event = outbox.findUnpublished(10, Set.of()).get(0);
        assertEquals("member.profile.updated", event.eventType());
        assertEquals(mediaId.toString(), event.payload().get("profileMediaId"));

        adapter.withdraw(id, Instant.parse("2026-12-11T00:00:00Z"));
        Document stored = mongo.getCollection("profiles").find(new Document("_id", id.toString())).first();
        assertFalse(stored.containsKey("profileMedia"));
        assertFalse(stored.containsKey("profileImageUrl"));
    }

    private static ProfileMedia photo(UUID mediaId) {
        UUID attachmentId = UUID.nameUUIDFromBytes(("attachment:" + mediaId).getBytes(StandardCharsets.UTF_8));
        return new ProfileMedia(mediaId, attachmentId, "a.jpg", "image/jpeg", 10,
                "/media-service/api/media/" + mediaId + "/file");
    }

    @Test
    void releaseWriteFailureRollsBackPhotoAndSnapshot() {
        UUID id = UUID.randomUUID();
        ProfileMedia previous = photo(UUID.randomUUID());
        adapter.createIfAbsent(id, Handle.of(id, null), new Nickname("Hello"));
        adapter.update(id, new ProfileChanges(null, false, null, true, previous.mediaId()), previous);
        MongoOutboxAdapter failing = spy(outbox);
        doThrow(new IllegalStateException("release write failed")).when(failing)
                .append(argThat(event -> event.eventType().equals("member.photo.released")));
        var service = new ProfileService(adapter, MEDIA, failing,
                new StoreTransactions(mongo.getMongoDatabaseFactory()));

        assertThrows(IllegalStateException.class,
                () -> service.update(id, new ProfileChanges(null, false, null, true, UUID.randomUUID())));

        assertEquals(previous, adapter.find(id).orElseThrow().profileMedia());
        assertTrue(outbox.findUnpublished(10, Set.of()).isEmpty());
    }

    @Test
    void legacyPhotoWithoutAttachmentIdCanBeReadAndReleased() {
        UUID id = UUID.randomUUID();
        ProfileMedia previous = photo(UUID.randomUUID());
        adapter.createIfAbsent(id, Handle.of(id, null), new Nickname("Hello"));
        adapter.update(id, new ProfileChanges(null, false, null, true, previous.mediaId()), previous);
        mongo.getCollection("profiles").updateOne(new Document("_id", id.toString()),
                new Document("$unset", new Document("profileMedia.attachmentId", "")));
        assertEquals(null, adapter.find(id).orElseThrow().profileMedia().attachmentId());
        var service = new ProfileService(adapter, MEDIA, outbox,
                new StoreTransactions(mongo.getMongoDatabaseFactory()));

        service.update(id, new ProfileChanges(null, false, null, true, null));

        assertEquals(null, adapter.find(id).orElseThrow().profileMedia());
        var releases = outbox.findUnpublished(10, Set.of()).stream()
                .filter(event -> event.eventType().equals("member.photo.released")).toList();
        assertEquals(1, releases.size());
        assertEquals(previous.attachmentId().toString(), releases.get(0).payload().get("attachmentId"));
    }

    @Test
    void concurrentPhotoChangesReleaseOnlyConnectionsActuallyReplaced() throws Exception {
        UUID id = UUID.randomUUID();
        ProfileMedia previous = photo(UUID.randomUUID());
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        adapter.createIfAbsent(id, Handle.of(id, null), new Nickname("Hello"));
        adapter.update(id, new ProfileChanges(null, false, null, true, previous.mediaId()), previous);
        var service = new ProfileService(adapter, MEDIA, outbox,
                new StoreTransactions(mongo.getMongoDatabaseFactory()));
        var executor = Executors.newFixedThreadPool(2);
        try {
            for (var result : executor.invokeAll(List.<Callable<Profile>>of(
                    () -> service.update(id, new ProfileChanges(null, false, null, true, first)),
                    () -> service.update(id, new ProfileChanges(null, false, null, true, second))))) {
                result.get();
            }
        } finally {
            executor.shutdownNow();
        }

        ProfileMedia current = adapter.find(id).orElseThrow().profileMedia();
        UUID intermediate = current.mediaId().equals(first) ? second : first;
        var releases = outbox.findUnpublished(10, Set.of()).stream()
                .filter(event -> event.eventType().equals("member.photo.released")).toList();
        assertEquals(2, releases.size());
        assertEquals(List.of(previous.attachmentId().toString(), photo(intermediate).attachmentId().toString()),
                releases.stream().map(event -> event.payload().get("attachmentId")).toList());
        assertTrue(releases.stream().noneMatch(event ->
                current.attachmentId().toString().equals(event.payload().get("attachmentId"))));
    }

    private static String token(String subject, String audience, String secret, String scope) {
        Instant now = Instant.now();
        var builder = Jwts.builder().issuer("gateway").audience().add(audience).and().subject(subject)
                .issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60)));
        if (scope != null) {
            builder.claim("scope", scope);
        }
        return builder.signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
