package com.kjh.member.profile.adapter.out.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.domain.model.ProfileMedia;
import com.kjh.member.security.ServiceTokenIssuer;
import java.net.SocketTimeoutException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class MediaProfileAdapterTest {

    private final UUID accountId = UUID.randomUUID();
    private final UUID mediaId = UUID.randomUUID();
    private final UUID attachmentId = UUID.randomUUID();
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final MediaProfileAdapter adapter =
            new MediaProfileAdapter(builder, new ServiceTokenIssuer("member-test-secret-for-hmac-32-bytes"));

    @Test
    void linksPhotoWithServiceTokenAndReturnsMediaRef() {
        expectLink().andExpect(header("X-Internal-Token", org.hamcrest.Matchers.startsWith("ey")))
                .andRespond(withSuccess("""
                        {"data":{"mediaId":"%s","attachmentId":"%s","fileName":"a.jpg","contentType":"image/jpeg",
                        "fileSize":1024,"fileUrl":"/media-service/api/media/%s/file"}}
                        """.formatted(mediaId, attachmentId, mediaId), MediaType.APPLICATION_JSON));

        assertEquals(new ProfileMedia(mediaId, attachmentId, "a.jpg", "image/jpeg", 1024,
                "/media-service/api/media/" + mediaId + "/file"), adapter.link(accountId, mediaId));
        server.verify();
    }

    @Test
    void rejectedReferenceIsInvalidProfileMedia() {
        for (HttpStatus status : new HttpStatus[] {HttpStatus.BAD_REQUEST, HttpStatus.NOT_FOUND, HttpStatus.CONFLICT}) {
            server.reset();
            expectLink().andRespond(withStatus(status));
            assertEquals(ProfileException.Reason.INVALID_PROFILE_MEDIA, failure().reason());
        }
    }

    @Test
    void outageAndTimeoutAreServiceUnavailable() {
        expectLink().andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertEquals(ProfileException.Reason.SERVICE_UNAVAILABLE, failure().reason());
        server.reset();
        expectLink().andRespond(withException(new SocketTimeoutException("read timed out")));
        assertEquals(ProfileException.Reason.SERVICE_UNAVAILABLE, failure().reason());
    }

    @Test
    void rejectedServiceTokenIsNotAUserError() {
        for (HttpStatus status : new HttpStatus[] {HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN}) {
            server.reset();
            expectLink().andRespond(withStatus(status));
            assertThrows(IllegalStateException.class, () -> adapter.link(accountId, mediaId));
        }
    }

    @Test
    void responseForAnotherMediaIsRejected() {
        expectLink().andRespond(withSuccess("""
                {"data":{"mediaId":"%s","fileName":"a.jpg","contentType":"image/jpeg",
                "fileSize":1,"fileUrl":"/x"}}
                """.formatted(UUID.randomUUID()), MediaType.APPLICATION_JSON));
        assertThrows(IllegalStateException.class, () -> adapter.link(accountId, mediaId));
    }

    private org.springframework.test.web.client.ResponseActions expectLink() {
        return server.expect(requestTo("http://media-service/api/internal/member-profiles/" + accountId
                        + "/photos/" + mediaId))
                .andExpect(method(HttpMethod.PUT));
    }

    @Test
    void resolvesLegacyAttachmentWithAuthenticatedGet() {
        server.expect(requestTo("http://media-service/api/internal/member-profiles/" + accountId
                        + "/photos/" + mediaId))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Token", org.hamcrest.Matchers.startsWith("ey")))
                .andRespond(withSuccess("""
                        {"data":{"mediaId":"%s","attachmentId":"%s","fileName":"a.jpg",
                        "contentType":"image/jpeg","fileSize":1,"fileUrl":"/x"}}
                        """.formatted(mediaId, attachmentId), MediaType.APPLICATION_JSON));

        assertEquals(attachmentId, adapter.attachmentId(accountId, mediaId));
        server.verify();
    }

    @Test
    void missingAttachmentIdIsRejected() {
        expectLink().andRespond(withSuccess("""
                {"data":{"mediaId":"%s","fileName":"a.jpg","contentType":"image/jpeg",
                "fileSize":1,"fileUrl":"/x"}}
                """.formatted(mediaId), MediaType.APPLICATION_JSON));

        assertThrows(IllegalStateException.class, () -> adapter.link(accountId, mediaId));
    }

    @Test
    void invalidAttachmentIdsAreRejected() {
        for (String invalid : new String[] {"", "not-a-uuid", "1-1-1-1-1"}) {
            server.reset();
            expectLink().andRespond(withSuccess("""
                    {"data":{"mediaId":"%s","attachmentId":"%s","fileName":"a.jpg",
                    "contentType":"image/jpeg","fileSize":1,"fileUrl":"/x"}}
                    """.formatted(mediaId, invalid), MediaType.APPLICATION_JSON));

            assertThrows(IllegalStateException.class, () -> adapter.link(accountId, mediaId));
        }
    }

    @Test
    void failedLegacyLookupDoesNotReturnAnAttachment() {
        server.expect(requestTo("http://media-service/api/internal/member-profiles/" + accountId
                        + "/photos/" + mediaId))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertEquals(ProfileException.Reason.SERVICE_UNAVAILABLE,
                assertThrows(ProfileException.class, () -> adapter.attachmentId(accountId, mediaId)).reason());
    }

    private ProfileException failure() {
        return assertThrows(ProfileException.class, () -> adapter.link(accountId, mediaId));
    }
}
