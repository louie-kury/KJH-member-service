package com.kjh.member.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ServiceTokenIssuerTest {

    private static final String SECRET = "member-test-secret-for-hmac-32-bytes";
    private static final Instant NOW = Instant.parse("2026-12-13T00:00:00.700Z");

    private final ServiceTokenIssuer issuer = new ServiceTokenIssuer(SECRET, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void signsAgreedMediaClaimsWithSharedSecret() {
        Claims claims = parse(issuer.issue("media-service", "profile-photos:manage"));

        assertEquals("member-service", claims.getIssuer());
        assertEquals("member-service", claims.getSubject());
        assertEquals(Set.of("media-service"), claims.getAudience());
        assertEquals("profile-photos:manage", claims.get("scope"));
        assertEquals(Date.from(Instant.parse("2026-12-13T00:00:00Z")), claims.getIssuedAt());
        assertEquals(Date.from(Instant.parse("2026-12-13T00:01:00Z")), claims.getExpiration());
        assertNotEquals(claims.getId(), parse(issuer.issue("media-service", "profile-photos:manage")).getId());
    }

    @Test
    void rejectsShortSecret() {
        assertThrows(IllegalStateException.class, () -> new ServiceTokenIssuer("short", Clock.systemUTC()));
    }

    private static Claims parse(String token) {
        return Jwts.parser().verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .clock(() -> Date.from(NOW)).build().parseSignedClaims(token).getPayload();
    }
}
