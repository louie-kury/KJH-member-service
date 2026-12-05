package com.kjh.member.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Date;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public final class InternalTokenVerifier {

    private final JwtParser parser;
    private final Clock clock;

    @Autowired
    public InternalTokenVerifier(@Value("${member.security.internal-token-secret}") String secret) {
        this(secret, Clock.systemUTC());
    }

    InternalTokenVerifier(String secret, Clock clock) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("MEMBER_INTERNAL_TOKEN_SECRET은 UTF-8 기준 32바이트 이상이어야 합니다.");
        }
        this.clock = clock;
        this.parser = Jwts.parser().verifyWith(Keys.hmacShaKeyFor(bytes))
                .requireIssuer("gateway").requireAudience("member-service")
                .clock(() -> Date.from(clock.instant())).build();
    }

    InternalIdentity verify(String token) {
        Claims claims = parser.parseSignedClaims(token).getPayload();
        if (claims.getExpiration() == null || !claims.getExpiration().toInstant().isAfter(clock.instant())) {
            throw new IllegalArgumentException("Expiration is required");
        }
        String subject = claims.getSubject();
        if ("auth-service".equals(subject)) {
            Date issuedAt = claims.getIssuedAt();
            if (issuedAt == null || issuedAt.toInstant().isAfter(clock.instant())) {
                throw new IllegalArgumentException("Issued-at is required for service tokens");
            }
            Duration lifetime = Duration.between(issuedAt.toInstant(), claims.getExpiration().toInstant());
            if (lifetime.isNegative() || lifetime.isZero() || lifetime.compareTo(Duration.ofSeconds(60)) > 0) {
                throw new IllegalArgumentException("Invalid service token lifetime");
            }
            Object scope = claims.get("scope");
            Set<String> scopes = scope instanceof String text
                    ? Arrays.stream(text.split(" +")).filter(value -> !value.isEmpty()).collect(Collectors.toSet())
                    : Set.of();
            return new InternalIdentity(null, Set.copyOf(scopes));
        }
        if (subject == null) {
            throw new IllegalArgumentException("Subject is required");
        }
        UUID accountId = UUID.fromString(subject);
        if (!accountId.toString().equalsIgnoreCase(subject)) {
            throw new IllegalArgumentException("Invalid UUID");
        }
        return new InternalIdentity(accountId, Set.of());
    }
}
