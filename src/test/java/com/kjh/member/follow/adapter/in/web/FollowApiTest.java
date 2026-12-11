package com.kjh.member.follow.adapter.in.web;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kjh.member.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.port.in.ManageFollowUseCase;
import com.kjh.member.security.InternalTokenFilter;
import com.kjh.member.security.InternalTokenVerifier;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

class FollowApiTest {

    private static final String SECRET = "member-test-secret-for-hmac-32-bytes";
    private static final String PREFIX = "/api/members/me/following/";
    private final UUID accountId = UUID.randomUUID();
    private final UUID targetId = UUID.randomUUID();
    private final ManageFollowUseCase follows = mock(ManageFollowUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new FollowController(follows))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new InternalTokenFilter(new InternalTokenVerifier(SECRET), JsonMapper.builder().build()))
                .build();
    }

    @Test
    void followAndRetryBothReturnFollowingState() throws Exception {
        String path = PREFIX + targetId;
        when(follows.follow(accountId, targetId)).thenReturn(true, false);
        for (int i = 0; i < 2; i++) {
            mvc.perform(user(post(path), path)).andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.following").value(true));
        }
        verify(follows, times(2)).follow(accountId, targetId);
    }

    @Test
    void unfollowAndRetryBothReturnUnfollowedState() throws Exception {
        String path = PREFIX + targetId;
        when(follows.unfollow(accountId, targetId)).thenReturn(true, false);
        for (int i = 0; i < 2; i++) {
            mvc.perform(user(delete(path), path)).andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.following").value(false));
        }
        verify(follows, times(2)).unfollow(accountId, targetId);
    }

    @Test
    void ignoresClientIdentityInHeadersBodyAndQuery() throws Exception {
        String path = PREFIX + targetId;
        for (var request : new MockHttpServletRequestBuilder[] {post(path), delete(path)}) {
            mvc.perform(user(request, path).header("X-Account-Id", UUID.randomUUID())
                            .queryParam("followerId", UUID.randomUUID().toString())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"followerId\":\"" + UUID.randomUUID() + "\"}"))
                    .andExpect(status().isOk());
        }
        verify(follows).follow(accountId, targetId);
        verify(follows).unfollow(accountId, targetId);
    }

    @Test
    void rejectsMalformedAndShortenedTargetUuidBeforeUseCase() throws Exception {
        for (String value : new String[] {"not-a-uuid", "1-1-1-1-1"}) {
            String path = PREFIX + value;
            for (var request : new MockHttpServletRequestBuilder[] {post(path), delete(path)}) {
                mvc.perform(user(request, path)).andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                        .andExpect(jsonPath("$.details[0].field").value("accountId"));
            }
        }
        verifyNoInteractions(follows);
    }

    @Test
    void acceptsCanonicalUuidWithUppercaseHexDigits() throws Exception {
        String path = PREFIX + targetId.toString().toUpperCase(java.util.Locale.ROOT);
        mvc.perform(user(post(path), path)).andExpect(status().isOk());
        verify(follows).follow(accountId, targetId);
    }

    @Test
    void rejectsMissingInvalidAndDuplicateTokensBeforeUseCase() throws Exception {
        String path = PREFIX + targetId;
        for (var request : new MockHttpServletRequestBuilder[] {post(path), delete(path)}) {
            mvc.perform(request.servletPath(path)).andExpect(status().isUnauthorized());
        }
        for (String value : new String[] {"invalid", "", " "}) {
            mvc.perform(post(path).servletPath(path).header("X-Internal-Token", value))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
        }
        mvc.perform(user(post(path), path).header("X-Internal-Token", "extra"))
                .andExpect(status().isUnauthorized());
        mvc.perform(user(delete(path), path).header("X-Internal-Token", "extra"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(follows);
    }

    @Test
    void rejectsServiceTokensEvenWithProfilePermissions() throws Exception {
        String path = PREFIX + targetId;
        String serviceToken = token("auth-service", "profiles:create nicknames:read");
        for (var request : new MockHttpServletRequestBuilder[] {post(path), delete(path)}) {
            mvc.perform(request.servletPath(path).header("X-Internal-Token", serviceToken))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
        }
        verifyNoInteractions(follows);
    }

    @Test
    void doesNotAuthorizeOtherMethodsMembersOrMatrixParameterPaths() throws Exception {
        String path = PREFIX + targetId;
        for (var request : new MockHttpServletRequestBuilder[] {get(path), put(path), patch(path)}) {
            mvc.perform(user(request, path)).andExpect(status().isForbidden());
        }
        for (String other : new String[] {"/api/members/" + UUID.randomUUID() + "/following/" + targetId,
                path + "/extra", path + ";v=1", "/api;v=1/members/me/following/" + targetId}) {
            mvc.perform(user(post(other), other)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(follows);
    }

    @Test
    void mapsDomainErrorsWithoutExposingInternalExceptions() throws Exception {
        String path = PREFIX + targetId;
        when(follows.follow(accountId, targetId)).thenThrow(
                new FollowException(FollowException.Reason.SELF_FOLLOW),
                new FollowException(FollowException.Reason.MEMBER_NOT_FOUND),
                new FollowException(FollowException.Reason.SERVICE_UNAVAILABLE,
                        new IllegalStateException("private database details")));
        mvc.perform(user(post(path), path)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SELF_FOLLOW"));
        mvc.perform(user(post(path), path)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("MEMBER_NOT_FOUND"));
        mvc.perform(user(post(path), path)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요."));
        when(follows.unfollow(accountId, targetId))
                .thenThrow(new FollowException(FollowException.Reason.SERVICE_UNAVAILABLE));
        mvc.perform(user(delete(path), path)).andExpect(status().isServiceUnavailable());
    }

    private MockHttpServletRequestBuilder user(MockHttpServletRequestBuilder request, String path) {
        return request.servletPath(path).header("X-Internal-Token", token(accountId.toString(), null));
    }

    private static String token(String subject, String scope) {
        Instant now = Instant.now();
        var builder = Jwts.builder().issuer("gateway").audience().add("member-service").and()
                .subject(subject).issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60)));
        if (scope != null) {
            builder.claim("scope", scope);
        }
        return builder.signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
