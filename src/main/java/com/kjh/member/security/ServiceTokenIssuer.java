package com.kjh.member.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// Signs member-service's own tokens for internal calls, following the Gateway service-token format.
@Component
public final class ServiceTokenIssuer {

    private static final String SERVICE = "member-service";

    private final SecretKey key;
    private final Clock clock;

    @Autowired
    public ServiceTokenIssuer(@Value("${member.security.media-token-secret}") String secret) {
        this(secret, Clock.systemUTC());
    }

    ServiceTokenIssuer(String secret, Clock clock) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("MEMBER_MEDIA_JWT_SECRET은 UTF-8 기준 32바이트 이상이어야 합니다.");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.clock = clock;
    }

    public String issue(String audience, String scope) {
        // JWT times are whole seconds; truncating keeps exp - iat at exactly 60 seconds.
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        return Jwts.builder()
                .issuer(SERVICE)
                .subject(SERVICE)
                .audience().add(audience).and()
                .id(UUID.randomUUID().toString())
                .claim("scope", scope)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(60)))
                .signWith(key)
                .compact();
    }
}
