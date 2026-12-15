package com.kjh.member.profile.adapter.out.media;

import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.domain.model.ProfileMedia;
import com.kjh.member.profile.application.port.out.ProfileMediaPort;
import com.kjh.member.security.ServiceTokenIssuer;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.client.loadbalancer.DeferringLoadBalancerInterceptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class MediaProfileAdapter implements ProfileMediaPort {

    private static final Logger LOGGER = LoggerFactory.getLogger(MediaProfileAdapter.class);
    private static final String LINK_URI =
            "http://media-service/api/internal/member-profiles/{accountId}/photos/{mediaId}";

    private final RestClient client;
    private final ServiceTokenIssuer tokens;

    // The interceptor resolves media-service through Eureka. It is applied only to this client: a shared
    // @LoadBalanced builder bean would also be picked up by the Eureka client itself.
    @Autowired
    public MediaProfileAdapter(DeferringLoadBalancerInterceptor loadBalancer, ServiceTokenIssuer tokens) {
        this(RestClient.builder().requestFactory(timeouts()).requestInterceptor(loadBalancer), tokens);
    }

    MediaProfileAdapter(RestClient.Builder builder, ServiceTokenIssuer tokens) {
        this.client = builder.build();
        this.tokens = tokens;
    }

    // Short limits keep a slow media service from holding the member's PATCH request.
    private static JdkClientHttpRequestFactory timeouts() {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        return factory;
    }

    @Override
    public ProfileMedia link(UUID accountId, UUID mediaId) {
        return exchange(client.put().uri(LINK_URI, accountId, mediaId), mediaId);
    }

    @Override
    public UUID attachmentId(UUID accountId, UUID mediaId) {
        return exchange(client.get().uri(LINK_URI, accountId, mediaId), mediaId).attachmentId();
    }

    private ProfileMedia exchange(RestClient.RequestHeadersSpec<?> request, UUID mediaId) {
        Envelope response;
        try {
            response = request
                    .header("X-Internal-Token", tokens.issue("media-service", "profile-photos:manage"))
                    .retrieve().body(Envelope.class);
        } catch (HttpClientErrorException exception) {
            if (exception.getStatusCode().isSameCodeAs(HttpStatus.UNAUTHORIZED)
                    || exception.getStatusCode().isSameCodeAs(HttpStatus.FORBIDDEN)) {
                // A rejected service token is our misconfiguration, not the member's input.
                LOGGER.error("Media service rejected the member-service token ({})", exception.getStatusCode());
                throw new IllegalStateException("Media service authentication failed", exception);
            }
            throw new ProfileException(ProfileException.Reason.INVALID_PROFILE_MEDIA, exception);
        } catch (RestClientException | IllegalStateException exception) {
            // 5xx, timeouts and I/O errors, or no registered media-service instance.
            LOGGER.warn("Media service unavailable ({})", exception.getClass().getSimpleName());
            throw new ProfileException(ProfileException.Reason.SERVICE_UNAVAILABLE, exception);
        }
        MediaRef media = response == null ? null : response.data();
        if (media == null || !mediaId.toString().equalsIgnoreCase(media.mediaId()) || media.fileUrl() == null
                || media.attachmentId() == null) {
            throw new IllegalStateException("Media service returned an unexpected link response");
        }
        UUID attachmentId;
        try {
            attachmentId = UUID.fromString(media.attachmentId());
            if (!attachmentId.toString().equalsIgnoreCase(media.attachmentId())) {
                throw new IllegalArgumentException("Non-canonical attachment UUID");
            }
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Media service returned an invalid attachment UUID", exception);
        }
        return new ProfileMedia(mediaId, attachmentId, media.fileName(), media.contentType(), media.fileSize(),
                media.fileUrl());
    }

    record Envelope(MediaRef data) {}

    record MediaRef(String mediaId, String attachmentId, String fileName, String contentType, long fileSize,
            String fileUrl) {}
}
