package com.kjh.member.profile.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.MemberStatus;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.domain.model.ProfileMedia;
import com.kjh.member.profile.application.port.in.CheckNicknameAvailabilityUseCase;
import com.kjh.member.profile.application.port.in.ManageProfileUseCase;
import com.kjh.member.profile.application.port.in.ReadMemberStatusUseCase;
import com.kjh.member.security.InternalTokenFilter;
import com.kjh.member.security.InternalTokenVerifier;
import com.kjh.member.withdrawal.application.port.in.WithdrawMemberUseCase;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

class ProfileApiTest {

    private static final String SECRET = "member-test-secret-for-hmac-32-bytes";
    private static final String ME = "/api/members/me";
    private static final String MINE = "/api/members/Caregiver01";
    private static final Handle HANDLE = new Handle("Caregiver01");
    private final UUID accountId = UUID.randomUUID();
    private final ManageProfileUseCase profiles = mock(ManageProfileUseCase.class);
    private final CheckNicknameAvailabilityUseCase nicknames = mock(CheckNicknameAvailabilityUseCase.class);
    private final WithdrawMemberUseCase withdrawals = mock(WithdrawMemberUseCase.class);
    private final ReadMemberStatusUseCase statuses = mock(ReadMemberStatusUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ProfileController(profiles, nicknames, withdrawals, statuses))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new InternalTokenFilter(new InternalTokenVerifier(SECRET), JsonMapper.builder().build()))
                .build();
    }

    @Test
    void getsProfileForVerifiedSubjectIgnoringClientIdentity() throws Exception {
        when(profiles.get(accountId)).thenReturn(new Profile(accountId, accountId.toString(), "초코보호자", null, null));
        mvc.perform(user(get(ME), ME).header("X-Account-Id", UUID.randomUUID()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.accountId").value(accountId.toString()))
                .andExpect(jsonPath("$.data.nickname").value("초코보호자"));
        verify(profiles).get(accountId);
    }

    @Test
    void getsOtherMemberProfileByHandle() throws Exception {
        UUID other = UUID.randomUUID();
        String path = "/api/members/Caregiver01";
        when(profiles.get(new Handle("Caregiver01")))
                .thenReturn(new Profile(other, "caregiver01", "초코보호자", null, null));
        mvc.perform(get(path).servletPath(path).header("X-Account-Id", UUID.randomUUID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accountId").value(other.toString()))
                .andExpect(jsonPath("$.data.handle").value("caregiver01"))
                .andExpect(jsonPath("$.data.email").doesNotExist())
                .andExpect(jsonPath("$.data.password").doesNotExist());
        mvc.perform(user(get(path), path)).andExpect(status().isOk());

        String social = "/api/members/" + other;
        when(profiles.get(new Handle(other.toString()))).thenThrow(
                new ProfileException(ProfileException.Reason.MEMBER_NOT_FOUND));
        mvc.perform(get(social).servletPath(social)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("MEMBER_NOT_FOUND"));
    }

    @Test
    void allowsPublicProfileReadUnderContextPath() throws Exception {
        String context = "/member";
        when(profiles.get(HANDLE)).thenReturn(new Profile(accountId, "caregiver01", "초코보호자", null, null));
        mvc.perform(get(context + MINE).contextPath(context).servletPath(MINE))
                .andExpect(status().isOk());
        verify(profiles).get(HANDLE);
    }

    @Test
    void rejectsMalformedHandleAndServiceTokens() throws Exception {
        for (String handle : new String[] {"abc", "has_underscore", "a".repeat(21)}) {
            String path = "/api/members/" + handle;
            mvc.perform(get(path).servletPath(path)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details[0].field").value("handle"));
        }
        String path = "/api/members/caregiver01";
        mvc.perform(service(get(path), path, "profiles:create")).andExpect(status().isForbidden());
        mvc.perform(user(put(path), path).contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isForbidden());
        verify(profiles, never()).get(any(Handle.class));
    }

    @Test
    void keepsOwnProfileWritesAndAmbiguousPathsProtected() throws Exception {
        for (String path : List.of(ME, ME + "/followers", ME + ";v=1", "/api/members/%6de",
                MINE + ";v=1", MINE + "/extra", "/api/internal/profiles/" + accountId)) {
            mvc.perform(get(java.net.URI.create(path)).servletPath(path)).andExpect(status().isUnauthorized());
        }
        for (String path : List.of(ME, MINE)) {
            mvc.perform(patch(path).servletPath(path).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"nickname\":\"Hello\"}")).andExpect(status().isUnauthorized());
        }
        String follow = MINE + "/following/target01";
        mvc.perform(put(follow).servletPath(follow)).andExpect(status().isUnauthorized());
        mvc.perform(delete(follow).servletPath(follow)).andExpect(status().isUnauthorized());
        verifyNoInteractions(profiles);
    }

    @Test
    void rejectsAmbiguousPatchPathsWithoutExecutingUseCase() throws Exception {
        for (String path : List.of(ME + ";v=1", "/api/members/%6de")) {
            mvc.perform(user(patch(java.net.URI.create(path)), path).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nickname\":\"Hello\"}"))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(profiles, nicknames);
    }
    @Test
    void legacyPatchChecksOwnershipThenUpdatesVerifiedSubject() throws Exception {
        when(profiles.get(HANDLE)).thenReturn(new Profile(accountId, HANDLE.value(), "OldName", null, null));
        when(profiles.update(eq(accountId), any()))
                .thenReturn(new Profile(accountId, HANDLE.value(), "Hello", null, null));
        mvc.perform(user(patch(MINE), MINE).header("X-Account-Id", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.accountId").value(accountId.toString()));
        verify(profiles).get(HANDLE);
        verify(profiles).update(accountId, new ProfileChanges(new Nickname("Hello"), false, null, false, null));
    }
    @Test
    void legacyPatchRejectsOtherMissingAndMalformedHandlesBeforeUpdating() throws Exception {
        when(profiles.get(new Handle("someone01")))
                .thenReturn(new Profile(UUID.randomUUID(), "someone01", "Other", null, null));
        when(profiles.get(new Handle("nobody01")))
                .thenThrow(new ProfileException(ProfileException.Reason.MEMBER_NOT_FOUND));
        mvc.perform(user(patch("/api/members/someone01"), "/api/members/someone01")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(user(patch("/api/members/nobody01"), "/api/members/nobody01")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(user(patch("/api/members/x"), "/api/members/x")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isBadRequest());
        verify(profiles, never()).update(any(), any());
        verifyNoInteractions(nicknames);
    }
    @Test
    void legacyPatchKeepsBodyValidationBeforeUpdating() throws Exception {
        when(profiles.get(HANDLE)).thenReturn(new Profile(accountId, HANDLE.value(), "Hello", null, null));
        mvc.perform(user(patch(MINE), MINE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"other\",\"nickname\":\"Hello\"}"))
                .andExpect(status().isBadRequest());
        verify(profiles, never()).update(any(), any());
    }
    @Test
    void patchUsesVerifiedSubjectIgnoringClientIdentity() throws Exception {
        when(profiles.update(eq(accountId), any()))
                .thenReturn(new Profile(accountId, null, "Hello", null, null));
        mvc.perform(user(patch(ME), ME).header("X-Account-Id", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.accountId").value(accountId.toString()));
        verify(profiles).update(accountId, new ProfileChanges(new Nickname("Hello"), false, null, false, null));
    }
    @Test
    void rejectsInvalidAndServiceTokensForProfilePatch() throws Exception {
        Instant now = Instant.now();
        String wrongAudience = Jwts.builder().issuer("gateway").audience().add("board-service").and()
                .subject(accountId.toString()).issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        String wrongSignature = Jwts.builder().issuer("gateway").audience().add("member-service").and()
                .subject(accountId.toString()).issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor("wrong-test-secret-for-hmac-32-bytes".getBytes(StandardCharsets.UTF_8)))
                .compact();
        for (String path : List.of(ME, MINE)) {
            mvc.perform(user(patch(path), path).header("X-Internal-Token", "extra")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                    .andExpect(status().isUnauthorized());
            for (String token : List.of("bad", wrongAudience, wrongSignature)) {
                mvc.perform(patch(path).servletPath(path).header("X-Internal-Token", token)
                                .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                        .andExpect(status().isUnauthorized());
            }
            mvc.perform(service(patch(path), path, "profiles:create")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                    .andExpect(status().isForbidden());
            mvc.perform(moderation(patch(path), path, "member-status:read")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(profiles, nicknames);
    }

    @Test
    void distinguishesOmittedFieldsAndExplicitNull() throws Exception {
        when(profiles.update(eq(accountId), any()))
                .thenReturn(new Profile(accountId, accountId.toString(), "Hello", null, null));
        mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON).content("{\"statusMessage\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.nickname").value("Hello"));
        verify(profiles).update(accountId, new ProfileChanges(null, true, null, false, null));
    }

    @Test
    void acceptsIndividualNicknamePhotoLinkAndPhotoReset() throws Exception {
        when(profiles.update(eq(accountId), any()))
                .thenReturn(new Profile(accountId, accountId.toString(), "Hello", null, null));
        mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isOk());
        verify(profiles).update(accountId, new ProfileChanges(new Nickname("Hello"), false, null, false, null));
        mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileMediaId\":null}"))
                .andExpect(status().isOk());
        verify(profiles).update(accountId, new ProfileChanges(null, false, null, true, null));
        UUID mediaId = UUID.randomUUID();
        ProfileMedia photo = new ProfileMedia(mediaId, UUID.randomUUID(), "a.jpg", "image/jpeg", 10,
                "/media/" + mediaId + "/file");
        when(profiles.update(eq(accountId), any()))
                .thenReturn(new Profile(accountId, accountId.toString(), "Hello", null, photo));
        mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileMediaId\":\"" + mediaId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.profileMedia.mediaId").value(mediaId.toString()))
                .andExpect(jsonPath("$.data.profileMedia.fileSize").value(10))
                .andExpect(jsonPath("$.data.profileMedia.fileUrl").value("/media/" + mediaId + "/file"));
        verify(profiles).update(accountId, new ProfileChanges(null, false, null, true, mediaId));
    }

    @Test
    void rejectsInvalidPatchBeforeExecutingUseCase() throws Exception {
        String[] invalid = {"{}", "{\"nickname\":null}", "{\"nickname\":\"!\",\"statusMessage\":\"hello\"}",
                "{\"statusMessage\":7}", "{\"statusMessage\":\"" + "가".repeat(101) + "\"}",
                "{\"profileImageUrl\":null}", "{\"profileMediaId\":\"not-a-uuid\"}", "{\"profileMediaId\":7}",
                "{\"accountId\":\"other\"}", "{\"handle\":\"someone01\"}", "[]", "null", "{"};
        for (String body : invalid) {
            mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(profiles, nicknames);
    }

    @Test
    void explainsInvalidPhotoIdsAndEmptyPatchesWithoutChangingData() throws Exception {
        mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileMediaId\":\"https://example.com/image.png\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("profileMediaId"))
                .andExpect(jsonPath("$.details[0].message").value(
                        "사진 번호는 UUID 문자열 또는 null로 입력해 주세요."));
        mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("EMPTY_PATCH"))
                .andExpect(jsonPath("$.message").value("수정할 항목을 한 개 이상 입력해 주세요."));
        verifyNoInteractions(profiles, nicknames);
    }

    @Test
    void mapsRejectedPhotoTo400AndMediaOutageTo503() throws Exception {
        String body = "{\"profileMediaId\":\"" + UUID.randomUUID() + "\"}";
        when(profiles.update(eq(accountId), any()))
                .thenThrow(new ProfileException(ProfileException.Reason.INVALID_PROFILE_MEDIA))
                .thenThrow(new ProfileException(ProfileException.Reason.SERVICE_UNAVAILABLE));
        mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PROFILE_MEDIA"))
                .andExpect(jsonPath("$.message").value("사용할 수 없는 프로필 사진입니다."));
        mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
    }

    @Test
    void acceptsOneHundredUnicodeCodePointsAndEmptyStatus() throws Exception {
        when(profiles.update(eq(accountId), any()))
                .thenReturn(new Profile(accountId, accountId.toString(), "Hello", "", null));
        for (String message : new String[] {"", "😀".repeat(100)}) {
            mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"statusMessage\":\"" + message + "\"}"))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void createsProfileAndReturnsNoContentForRetry() throws Exception {
        String path = "/api/internal/profiles/" + accountId;
        when(profiles.create(accountId, Handle.of(accountId, null), new Nickname("Hello"))).thenReturn(true, false);
        mvc.perform(service(post(path), path, "profiles:create").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.accountId").value(accountId.toString()));
        mvc.perform(service(post(path), path, "profiles:create").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        mvc.perform(service(put(path), path, "profiles:create").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void usesLoginIdAsHandleAndAccountIdForSocialAccounts() throws Exception {
        String path = "/api/internal/profiles/" + accountId;
        when(profiles.create(accountId, new Handle("Caregiver01"), new Nickname("Hello"))).thenReturn(true);
        mvc.perform(service(post(path), path, "profiles:create").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Hello\",\"loginId\":\"Caregiver01\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.handle").value("Caregiver01"));
        when(profiles.create(accountId, new Handle(accountId.toString()), new Nickname("Hello"))).thenReturn(true);
        mvc.perform(service(post(path), path, "profiles:create").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Hello\",\"loginId\":null}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.handle").value(accountId.toString()));
    }

    @Test
    void rejectsInvalidLoginIdWithoutCreating() throws Exception {
        String path = "/api/internal/profiles/" + accountId;
        String uuidLoginId = "\"" + UUID.randomUUID() + "\"";
        for (String loginId : new String[] {"\"abc\"", "\"me\"", "\"has space\"", "1234", uuidLoginId}) {
            mvc.perform(service(post(path), path, "profiles:create").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nickname\":\"Hello\",\"loginId\":" + loginId + "}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details[0].field").value("loginId"));
        }
        verifyNoInteractions(profiles);
    }

    @Test
    void reportsHandleConflictAsDistinctCode() throws Exception {
        String path = "/api/internal/profiles/" + accountId;
        when(profiles.create(any(), any(), any()))
                .thenThrow(new ProfileException(ProfileException.Reason.HANDLE_ALREADY_EXISTS));
        mvc.perform(service(post(path), path, "profiles:create").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Hello\",\"loginId\":\"caregiver01\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errorCode").value("HANDLE_ALREADY_EXISTS"));
    }

    @Test
    void reportsProfileDataWithoutReturningIt() throws Exception {
        String path = "/api/internal/profiles/" + accountId;
        when(profiles.get(accountId)).thenReturn(new Profile(accountId, accountId.toString(), "Hello", null, null));
        mvc.perform(service(get(path), path, "profiles:create"))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        when(profiles.get(accountId)).thenThrow(new ProfileException(ProfileException.Reason.PROFILE_NOT_FOUND));
        mvc.perform(service(get(path), path, "profiles:create")).andExpect(status().isNotFound());
    }

    @Test
    void serviceCanCheckAvailabilityWithReadPermissionOnly() throws Exception {
        String path = "/api/internal/nicknames/availability";
        when(nicknames.isAvailable(new Nickname("Hello"))).thenReturn(false);
        mvc.perform(service(get(path), path, "nicknames:read").param("nickname", "Hello"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.available").value(false));
        mvc.perform(service(get(path), path, "profiles:create").param("nickname", "Hello"))
                .andExpect(status().isForbidden());
    }

    @Test
    void deniesMissingDuplicateInvalidTokensAndCrossIdentityAccess() throws Exception {
        mvc.perform(get(ME).servletPath(ME)).andExpect(status().isUnauthorized());
        mvc.perform(user(get(ME), ME).header("X-Internal-Token", "extra")).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).servletPath(ME).header("X-Internal-Token", "bad"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
        String path = "/api/internal/profiles/" + accountId;
        mvc.perform(user(post(path), path).contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(service(post(path), path, "").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(service(get(ME), ME, "profiles:create")).andExpect(status().isForbidden());
        verifyNoInteractions(profiles, nicknames);
    }

    @Test
    void authServiceWithWithdrawScopeCleansUpAndRetriesReturnNoContent() throws Exception {
        String path = "/api/internal/profiles/" + accountId;
        mvc.perform(service(delete(path), path, "profiles:withdraw")).andExpect(status().isNoContent());
        mvc.perform(service(delete(path), path, "profiles:withdraw")).andExpect(status().isNoContent());
        verify(withdrawals, times(2)).withdraw(accountId);

        doThrow(new ProfileException(ProfileException.Reason.SERVICE_UNAVAILABLE)).when(withdrawals).withdraw(accountId);
        mvc.perform(service(delete(path), path, "profiles:withdraw")).andExpect(status().isServiceUnavailable());
        String invalid = "/api/internal/profiles/not-a-uuid";
        mvc.perform(service(delete(invalid), invalid, "profiles:withdraw")).andExpect(status().isBadRequest());
    }

    @Test
    void withdrawalRejectsMissingTokenUserTokenAndOtherScopes() throws Exception {
        String path = "/api/internal/profiles/" + accountId;
        mvc.perform(delete(path).servletPath(path)).andExpect(status().isUnauthorized());
        mvc.perform(user(delete(path), path)).andExpect(status().isForbidden());
        mvc.perform(service(delete(path), path, "profiles:create")).andExpect(status().isForbidden());
        mvc.perform(service(delete(path), path, "nicknames:read")).andExpect(status().isForbidden());
        mvc.perform(service(post(path), path, "profiles:withdraw").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(profiles, nicknames, withdrawals);
    }

    @Test
    void matrixParametersCannotBypassInternalApiAuthentication() throws Exception {
        for (String path : new String[] {"/api;v=1/internal/profiles/" + accountId,
                "/api/internal;v=1/profiles/" + accountId}) {
            mvc.perform(post(path).servletPath(path).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nickname\":\"Hello\"}"))
                    .andExpect(status().isUnauthorized());
            mvc.perform(user(post(path), path).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nickname\":\"Hello\"}"))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(profiles, nicknames);
    }

    @Test
    void mapsMissingProfileConflictAndStorageFailureToAuthErrorShape() throws Exception {
        when(profiles.get(accountId)).thenThrow(new ProfileException(ProfileException.Reason.PROFILE_NOT_FOUND),
                new ProfileException(ProfileException.Reason.SERVICE_UNAVAILABLE));
        mvc.perform(user(get(ME), ME)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404)).andExpect(jsonPath("$.errorCode").value("PROFILE_NOT_FOUND"));
        when(profiles.update(eq(accountId), any()))
                .thenThrow(new ProfileException(ProfileException.Reason.NICKNAME_ALREADY_EXISTS),
                        new ProfileException(ProfileException.Reason.SERVICE_UNAVAILABLE),
                        new ProfileException(ProfileException.Reason.PROFILE_NOT_FOUND));
        mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errorCode").value("NICKNAME_ALREADY_EXISTS"));
        mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
        mvc.perform(user(patch(ME), ME).contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hello\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("PROFILE_NOT_FOUND"));
        mvc.perform(user(get(ME), ME)).andExpect(status().isServiceUnavailable());
    }

    @Test
    void moderationReadsMemberStatusAndMissingMemberIsNotFound() throws Exception {
        String path = "/api/internal/members/" + accountId + "/status";
        when(statuses.status(accountId)).thenReturn(MemberStatus.ACTIVE, MemberStatus.WITHDRAWN)
                .thenThrow(new ProfileException(ProfileException.Reason.MEMBER_NOT_FOUND),
                        new ProfileException(ProfileException.Reason.SERVICE_UNAVAILABLE));
        mvc.perform(moderation(get(path), path, "member-status:read")).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200)).andExpect(jsonPath("$.data.status").value("ACTIVE"));
        mvc.perform(moderation(get(path), path, "member-status:read"))
                .andExpect(jsonPath("$.data.status").value("WITHDRAWN"));
        mvc.perform(moderation(get(path), path, "member-status:read")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404)).andExpect(jsonPath("$.errorCode").value("MEMBER_NOT_FOUND"));
        mvc.perform(moderation(get(path), path, "member-status:read")).andExpect(status().isServiceUnavailable());
        for (String invalid : List.of("/api/internal/members/not-a-uuid/status", "/api/internal/members/1-1-1-1-1/status")) {
            mvc.perform(moderation(get(invalid), invalid, "member-status:read")).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        }
        verify(statuses, times(4)).status(any());
    }

    @Test
    void memberStatusRequiresModerationServiceWithReadScope() throws Exception {
        String path = "/api/internal/members/" + accountId + "/status";
        mvc.perform(get(path).servletPath(path)).andExpect(status().isUnauthorized());
        mvc.perform(user(get(path), path)).andExpect(status().isForbidden());
        mvc.perform(moderation(get(path), path, "profiles:create")).andExpect(status().isForbidden());
        // Auth service tokens cannot read status even with the scope, and Gateway cannot sign as Moderation.
        mvc.perform(service(get(path), path, "member-status:read")).andExpect(status().isForbidden());
        mvc.perform(get(path).servletPath(path).header("X-Internal-Token",
                token("gateway", "moderation-service", "member-status:read"))).andExpect(status().isUnauthorized());
        // A Moderation token must not reach Auth-only or user APIs.
        String profile = "/api/internal/profiles/" + accountId;
        mvc.perform(moderation(delete(profile), profile, "profiles:withdraw")).andExpect(status().isForbidden());
        mvc.perform(moderation(get(ME), ME, "member-status:read")).andExpect(status().isForbidden());
        verifyNoInteractions(profiles, nicknames, withdrawals, statuses);
    }

    private MockHttpServletRequestBuilder user(MockHttpServletRequestBuilder request, String path) {
        return request.servletPath(path).header("X-Internal-Token", token(accountId.toString(), null));
    }

    private MockHttpServletRequestBuilder service(MockHttpServletRequestBuilder request, String path, String scope) {
        return request.servletPath(path).header("X-Internal-Token", token("auth-service", scope));
    }

    private MockHttpServletRequestBuilder moderation(MockHttpServletRequestBuilder request, String path, String scope) {
        return request.servletPath(path)
                .header("X-Internal-Token", token("moderation-service", "moderation-service", scope));
    }

    private static String token(String subject, String scope) {
        return token("gateway", subject, scope);
    }

    private static String token(String issuer, String subject, String scope) {
        Instant now = Instant.now();
        var builder = Jwts.builder().issuer(issuer).audience().add("member-service").and()
                .subject(subject).issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60)));
        if (scope != null) {
            builder.claim("scope", scope);
        }
        return builder.signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
