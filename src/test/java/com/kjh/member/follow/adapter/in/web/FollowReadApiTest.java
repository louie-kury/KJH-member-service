package com.kjh.member.follow.adapter.in.web;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kjh.member.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.member.follow.application.domain.model.FollowDirection;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.port.in.FollowCountsResult;
import com.kjh.member.follow.application.port.in.FollowPageResult;
import com.kjh.member.follow.application.port.in.ReadFollowUseCase;
import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.security.InternalTokenFilter;
import com.kjh.member.security.InternalTokenVerifier;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

class FollowReadApiTest {

    private static final String SECRET = "member-test-secret-for-hmac-32-bytes";
    private static final Handle OWNER = new Handle("owner1");
    private final ReadFollowUseCase follows = mock(ReadFollowUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new FollowReadController(follows))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new InternalTokenFilter(new InternalTokenVerifier(SECRET), JsonMapper.builder().build()))
                .build();
    }

    @Test
    void authenticatedUserCanReadAnotherMembersListWithDefaultLimitAndNullableFields() throws Exception {
        when(follows.list(OWNER, FollowDirection.FOLLOWERS, 20, null)).thenReturn(new FollowPageResult(
                List.of(new FollowPageResult.Member(UUID.randomUUID(), "peer01", Instant.EPOCH, "Peer", null)), null));
        String path = path("followers");
        mvc.perform(get(path).servletPath(path).header("X-Internal-Token", userToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.items[0].handle").value("peer01"))
                .andExpect(jsonPath("$.data.items[0].nickname").value("Peer"))
                .andExpect(jsonPath("$.data.items[0].profileImageUrl").isEmpty())
                .andExpect(jsonPath("$.data.nextCursor").isEmpty());
        verify(follows).list(OWNER, FollowDirection.FOLLOWERS, 20, null);
    }

    @Test
    void passesFollowingDirectionExplicitLimitAndCursor() throws Exception {
        when(follows.list(OWNER, FollowDirection.FOLLOWING, 100, "previous"))
                .thenReturn(new FollowPageResult(List.of(), "next"));
        String path = path("following");
        mvc.perform(get(path).servletPath(path).header("X-Internal-Token", userToken())
                        .param("limit", "100").param("cursor", "previous"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty())
                .andExpect(jsonPath("$.data.nextCursor").value("next"));
        verify(follows).list(OWNER, FollowDirection.FOLLOWING, 100, "previous");
    }

    @Test
    void returnsBothCountsIncludingZero() throws Exception {
        when(follows.counts(OWNER)).thenReturn(new FollowCountsResult(0, 9));
        String path = path("follow-counts");
        mvc.perform(get(path).servletPath(path).header("X-Internal-Token", userToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.followersCount").value(0))
                .andExpect(jsonPath("$.data.followingCount").value(9));
    }

    @Test
    void permitsAnonymousListsAndCountsIgnoringClientIdentity() throws Exception {
        when(follows.list(OWNER, FollowDirection.FOLLOWERS, 20, null))
                .thenReturn(new FollowPageResult(java.util.List.of(), null));
        when(follows.list(OWNER, FollowDirection.FOLLOWING, 20, null))
                .thenReturn(new FollowPageResult(java.util.List.of(), null));
        when(follows.counts(OWNER)).thenReturn(new FollowCountsResult(0, 0));
        for (String suffix : new String[] {"followers", "following", "follow-counts"}) {
            String path = path(suffix);
            mvc.perform(get(path).servletPath(path).header("X-Account-Id", UUID.randomUUID()))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void rejectsInvalidDuplicateAndServiceTokensOnEveryReadRoute() throws Exception {
        for (String suffix : new String[] {"followers", "following", "follow-counts"}) {
            String path = path(suffix);
            mvc.perform(get(path).servletPath(path).header("X-Internal-Token", "bad"))
                    .andExpect(status().isUnauthorized());
            mvc.perform(get(path).servletPath(path).header("X-Internal-Token", userToken(), userToken()))
                    .andExpect(status().isUnauthorized());
            mvc.perform(get(path).servletPath(path).header("X-Internal-Token", token("auth-service")))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(follows);
    }

    @Test
    void rejectsMalformedHandleLimitAndUnauthorizedMethodsAndPaths() throws Exception {
        String path = path("followers");
        mvc.perform(get(path).servletPath(path).param("limit", "abc"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        for (String invalid : new String[] {"abc", "a_b_c", "1-1-1-1-1"}) {
            String invalidPath = "/api/members/" + invalid + "/followers";
            mvc.perform(get(invalidPath).servletPath(invalidPath))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        }
        mvc.perform(post(path).servletPath(path).header("X-Internal-Token", userToken()))
                .andExpect(status().isForbidden());
        for (String invalid : new String[] {path + "/extra", path + ";v=1",
                "/api;v=1/members/" + OWNER.value() + "/followers"}) {
            mvc.perform(get(invalid).servletPath(invalid).header("X-Internal-Token", userToken()))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(follows);
    }

    @Test
    void mapsMissingMemberStorageAndPaginationFailures() throws Exception {
        String path = path("following");
        when(follows.list(OWNER, FollowDirection.FOLLOWING, 20, null)).thenThrow(
                new FollowException(FollowException.Reason.MEMBER_NOT_FOUND),
                new FollowException(FollowException.Reason.SERVICE_UNAVAILABLE),
                new FollowException(FollowException.Reason.INVALID_CURSOR),
                new FollowException(FollowException.Reason.INVALID_PAGE_SIZE));
        for (int code : new int[] {404, 503, 400, 400}) {
            mvc.perform(get(path).servletPath(path))
                    .andExpect(status().is(code));
        }
    }

    private String path(String suffix) {
        return "/api/members/" + OWNER.value() + "/" + suffix;
    }

    private static String userToken() {
        return token(UUID.randomUUID().toString());
    }

    private static String token(String subject) {
        Instant now = Instant.now();
        return Jwts.builder().issuer("gateway").audience().add("member-service").and().subject(subject)
                .issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60)))
                .claim("scope", "profiles:create nicknames:read")
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
