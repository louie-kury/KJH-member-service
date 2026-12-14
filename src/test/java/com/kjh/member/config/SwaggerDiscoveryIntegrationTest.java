package com.kjh.member.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.kjh.member.follow.adapter.out.mongo.MongoFollowAdapter;
import com.kjh.member.outbox.adapter.out.mongo.MongoOutboxAdapter;
import com.kjh.member.profile.adapter.out.mongo.MongoProfileAdapter;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "member.security.internal-token-secret=member-test-secret-for-hmac-32-bytes",
        "member.security.media-token-secret=member-media-test-secret-hmac-32-bytes",
        "spring.mongodb.uri=mongodb://127.0.0.1:1/member_swagger_test?serverSelectionTimeoutMS=100",
        "eureka.client.enabled=true",
        "eureka.instance.hostname=member-test.invalid",
        "eureka.client.initial-instance-info-replication-interval-seconds=1"
})
@DirtiesContext
class SwaggerDiscoveryIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final AtomicReference<String> REGISTRATION = new AtomicReference<>();
    private static final CountDownLatch REGISTERED = new CountDownLatch(1);
    private static final HttpServer EUREKA = eurekaServer();
    private final HttpClient client = HttpClient.newHttpClient();

    @MockitoBean
    private MongoProfileAdapter profiles;

    @MockitoBean
    private MongoFollowAdapter follows;

    @MockitoBean
    private MongoOutboxAdapter outbox;

    @Value("${local.server.port}")
    private int port;

    @DynamicPropertySource
    static void discoveryAddress(DynamicPropertyRegistry registry) {
        registry.add("eureka.client.service-url.defaultZone",
                () -> "http://127.0.0.1:" + EUREKA.getAddress().getPort() + "/eureka/");
    }

    @AfterAll
    static void stopEureka() {
        EUREKA.stop(0);
    }

    @Test
    void publishesActualOpenApiWithRequestAndResponseContracts() throws Exception {
        var response = get("/api/docs");
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode document = JSON.readTree(response.body());
        assertThat(document.path("openapi").asString()).startsWith("3.");
        assertThat(document.at("/paths/~1api~1members~1me/get/parameters").toString())
                .doesNotContain("accountId");
        assertThat(document.at("/paths/~1api~1members~1me/get/security/0/internalToken").isArray()).isTrue();
        assertThat(document.at("/components/securitySchemes/internalToken/name").asString())
                .isEqualTo("X-Internal-Token");
        assertThat(document.at("/components/securitySchemes/authServiceKey/name").asString())
                .isEqualTo("X-Auth-Service-Key");
        assertThat(document.at("/paths/~1api~1members~1me/patch").isMissingNode()).isTrue();
        JsonNode patch = document.at("/paths/~1api~1members~1{handle}/patch");
        assertThat(patch.at("/requestBody/content/application~1json/schema/$ref").asString())
                .endsWith("/PatchProfileRequest");
        assertThat(patch.at("/parameters/0/name").asString()).isEqualTo("handle");
        assertThat(patch.at("/parameters/0/description").asString()).contains("GET /api/members/me");
        assertThat(patch.at("/responses/403/$ref").asString()).endsWith("/NotOwnHandle");
        assertThat(patch.at("/responses/404/$ref").asString()).endsWith("/MemberNotFound");
        assertThat(document.at("/components/schemas/PatchProfileRequest/additionalProperties").asBoolean()).isFalse();
        assertThat(document.at("/components/schemas/PatchProfileRequest/minProperties").asInt()).isEqualTo(1);
        assertThat(document.at("/paths/~1api~1internal~1profiles~1{accountId}/post/responses/201").isMissingNode())
                .isFalse();
        assertThat(document.at("/paths/~1api~1internal~1profiles~1{accountId}/put").isMissingNode()).isTrue();
        assertThat(document.at("/paths/~1api~1internal~1profiles~1{accountId}/post/responses/204/content")
                .isMissingNode()).isTrue();
        assertThat(document.at("/paths/~1api~1internal~1nicknames~1availability/get/responses/200")
                .isMissingNode()).isFalse();
        assertThat(document.at("/components/schemas/ErrorResponse").isMissingNode()).isFalse();
        assertThat(document.at("/components/schemas/FieldError").isMissingNode()).isFalse();
    }

    @Test
    void documentsFollowMethodsIdentityAndSuccessState() throws Exception {
        JsonNode document = JSON.readTree(get("/api/docs").body());
        assertThat(document.at("/paths/~1api~1members~1me~1following~1{accountId}").isMissingNode()).isTrue();
        JsonNode path = document.at("/paths/~1api~1members~1{handle}~1following~1{targetHandle}");
        assertThat(path.path("post").isMissingNode()).isTrue();
        for (String method : new String[] {"put", "delete"}) {
            JsonNode operation = path.path(method);
            assertThat(operation.path("security").get(0).path("internalToken").isArray()).isTrue();
            assertThat(operation.path("parameters").size()).isEqualTo(2);
            assertThat(operation.at("/parameters/0/name").asString()).isEqualTo("handle");
            assertThat(operation.at("/parameters/0/description").asString()).contains("GET /api/members/me");
            assertThat(operation.at("/parameters/1/name").asString()).isEqualTo("targetHandle");
            for (JsonNode parameter : operation.path("parameters")) {
                assertThat(parameter.path("in").asString()).isEqualTo("path");
                assertThat(parameter.path("required").asBoolean()).isTrue();
            }
            assertThat(operation.path("description").asString()).contains("본인", "이미");
            assertThat(operation.at("/responses/403/$ref").asString()).endsWith("/NotOwnHandle");
            assertThat(operation.at("/responses/404/$ref").asString()).endsWith("/MemberNotFound");
            assertThat(operation.path("requestBody").isMissingNode()).isTrue();
            assertThat(operation.at("/responses/204").isMissingNode()).isTrue();
            JsonNode response = operation.at("/responses/200/content/application~1json");
            assertThat(response.at("/schema/$ref").asString()).endsWith("/FollowResult");
            JsonNode example = response.at("/example");
            assertThat(example.path("code").asInt()).isEqualTo(200);
            assertThat(example.at("/data/following").isBoolean()).isTrue();
            assertThat(example.at("/data/following").asBoolean()).isEqualTo(method.equals("put"));
            for (String status : new String[] {"400", "401", "403", "503"}) {
                assertThat(operation.path("responses").has(status)).isTrue();
            }
        }
        assertThat(document.at("/components/schemas/FollowResult/properties/data/$ref").asString())
                .endsWith("/FollowResponse");
        assertThat(document.at("/components/schemas/FollowResponse/properties/following/type").asString())
                .isEqualTo("boolean");
        assertThat(document.at("/components/schemas/FollowResponse/required").toString()).contains("following");
        assertThat(document.at("/components/responses/MemberNotFound/content/application~1json"
                + "/examples/response/value/errorCode").asString()).isEqualTo("MEMBER_NOT_FOUND");
        assertThat(document.at("/components/responses/NotOwnHandle/content/application~1json"
                + "/examples/response/value/errorCode").asString()).isEqualTo("FORBIDDEN");
    }

    @Test
    void documentsHandleOverviewInternalTitlesAndConciseDescriptions() throws Exception {
        JsonNode document = JSON.readTree(get("/api/docs").body());
        assertThat(document.at("/info/description").asString())
                .contains("handle이란?", "로그인 아이디", "계정 UUID", "GET /api/members/me", "대소문자");
        JsonNode publicProfile = document.at("/paths/~1api~1members~1{handle}/get");
        assertThat(publicProfile.path("security").isMissingNode() || publicProfile.path("security").isEmpty()).isTrue();
        assertThat(document.at("/components/schemas/ProfileResponse/properties").propertyNames())
                .containsExactlyInAnyOrder("accountId", "handle", "nickname", "statusMessage", "profileMedia");
        JsonNode internal = document.at("/paths/~1api~1internal~1profiles~1{accountId}");
        for (String method : new String[] {"get", "post", "delete"}) {
            assertThat(internal.path(method).path("summary").asString()).isNotBlank();
            assertThat(internal.path(method).path("description").asString()).contains("프론트에서 직접 호출하지 않습니다");
        }
        assertThat(internal.at("/get/responses/204/content").isMissingNode()).isTrue();
        for (JsonNode path : document.path("paths")) {
            for (String method : new String[] {"get", "post", "put", "patch", "delete"}) {
                if (!path.has(method)) {
                    continue;
                }
                String description = path.path(method).path("description").asString();
                assertThat(description).isNotBlank();
                assertThat(description.strip().lines().count()).isLessThanOrEqualTo(2);
            }
        }
    }

    @Test
    void documentsPublicReadRoutesPaginationAndMemberFields() throws Exception {
        JsonNode document = JSON.readTree(get("/api/docs").body());
        for (String suffix : new String[] {"followers", "following", "follow-counts"}) {
            JsonNode operation = document.at("/paths/~1api~1members~1{handle}~1" + suffix + "/get");
            assertThat(operation.path("security").isMissingNode() || operation.path("security").isEmpty()).isTrue();
            assertThat(operation.at("/responses/200").isMissingNode()).isFalse();
            assertThat(operation.at("/parameters/0/name").asString()).isEqualTo("handle");
            for (String status : new String[] {"400", "401", "403", "404", "503"}) {
                assertThat(operation.path("responses").has(status)).isTrue();
            }
            if (!suffix.equals("follow-counts")) {
                assertThat(operation.path("parameters").size()).isEqualTo(3);
                JsonNode limit = null;
                for (JsonNode parameter : operation.path("parameters")) {
                    if (parameter.path("name").asString().equals("limit")) {
                        limit = parameter.path("schema");
                    }
                }
                assertThat(limit).isNotNull();
                assertThat(limit.path("minimum").asInt()).isEqualTo(1);
                assertThat(limit.path("maximum").asInt()).isEqualTo(100);
                assertThat(limit.path("default").asInt()).isEqualTo(20);
                assertThat(operation.at("/responses/200/content/application~1json/schema/$ref").asString())
                        .endsWith("/FollowPageResult");
            }
        }
        assertThat(document.at("/components/schemas/FollowPageResponse/required").toString())
                .contains("items", "nextCursor");
        JsonNode item = document.at("/components/schemas/FollowPageResponse/properties/items/items/$ref");
        String schema = item.asString().substring("#/components/schemas/".length());
        assertThat(document.at("/components/schemas/" + schema + "/properties").propertyNames())
                .containsExactlyInAnyOrder("accountId", "handle", "createdAt", "nickname", "profileImageUrl");
    }

    @Test
    void servesSwaggerConfigurationAndUiAssetsWithoutAnInternalToken() throws Exception {
        var config = get("/api/docs/swagger-config");
        assertThat(config.statusCode()).isEqualTo(200);
        assertThat(JSON.readTree(config.body()).path("url").asString()).isEqualTo("/api/docs");
        var ui = get("/swagger-ui/index.html");
        assertThat(ui.statusCode()).isEqualTo(200);
        assertThat(ui.body()).contains("Swagger UI");
        assertThat(get("/swagger-ui/swagger-ui-bundle.js").statusCode()).isEqualTo(200);
    }

    @Test
    void keepsBusinessInternalAndLookalikeDocumentationPathsProtected() throws Exception {
        JsonNode document = JSON.readTree(get("/api/docs").body());
        JsonNode documentedError = document.at(
                "/components/responses/Unauthorized/content/application~1json/examples/response/value");
        assertThat(documentedError.properties().stream().map(entry -> entry.getKey()).toList())
                .containsExactly("code", "errorCode", "message");
        JsonNode fieldError = document.at(
                "/components/responses/BadRequest/content/application~1json/examples/fieldValidation/value");
        assertThat(fieldError.properties().stream().map(entry -> entry.getKey()).toList())
                .containsExactly("code", "errorCode", "message", "details");
        for (String path : new String[] {"/api/members/me", "/api/internal/nicknames/availability?nickname=Hello",
                "/api/docs/private", "/api/docs-extra", "/api/docs/swagger-config/private"}) {
            var response = get(path);
            assertThat(response.statusCode()).as(path).isEqualTo(401);
            assertThat(JSON.readTree(response.body()).path("errorCode").asString()).isEqualTo("UNAUTHORIZED");
            assertThat(JSON.readTree(response.body())).as("Swagger 예시와 실제 오류 응답: %s", path)
                    .isEqualTo(documentedError);
            assertThat(JSON.readTree(response.body()).properties().stream().map(entry -> entry.getKey()).toList())
                    .containsExactly("code", "errorCode", "message");
        }
    }

    @Test
    void keepsEncodedAndMatrixParameterMemberReadsProtected() throws Exception {
        for (String suffix : new String[] {"", "/followers", "/following", "/follow-counts"}) {
            for (String memberPath : new String[] {
                    "/api/members/%63aregiver01", "/api/members/caregiver01;v=1",
                    "/api/members;v=1/caregiver01", "/%61pi/members/caregiver01"}) {
                String path = memberPath + suffix;
                var response = get(path);
                assertThat(response.statusCode()).as(path).isEqualTo(401);
                assertThat(JSON.readTree(response.body()).path("errorCode").asString()).isEqualTo("UNAUTHORIZED");
            }
        }
    }

    @Test
    void registersTheConfiguredMemberHostAndActualHttpPortWithEureka() throws Exception {
        assertThat(REGISTERED.await(20, TimeUnit.SECONDS)).isTrue();
        JsonNode instance = JSON.readTree(REGISTRATION.get()).path("instance");
        assertThat(instance.path("app").asString()).isEqualTo("MEMBER-SERVICE");
        assertThat(instance.path("hostName").asString()).isEqualTo("member-test.invalid");
        assertThat(instance.path("port").path("$").asInt()).isEqualTo(port);
        assertThat(instance.path("status").asString()).isEqualTo("UP");
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer eurekaServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/eureka/", exchange -> {
                if (exchange.getRequestMethod().equals("POST")) {
                    REGISTRATION.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    REGISTERED.countDown();
                    exchange.sendResponseHeaders(204, -1);
                } else {
                    exchange.sendResponseHeaders(200, -1);
                }
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException("테스트 Eureka HTTP 수신기를 시작하지 못했습니다.", exception);
        }
    }
}
