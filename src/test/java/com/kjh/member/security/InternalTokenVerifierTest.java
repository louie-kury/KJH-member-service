package com.kjh.member.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InternalTokenVerifierTest {

    private static final String SECRET = "member-test-secret-for-hmac-32-bytes";
    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");
    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private final InternalTokenVerifier verifier = new InternalTokenVerifier(SECRET, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void verifiesExistingGatewayUserClaimsAndUsesSubject() {
        var identity = verifier.verify(sign(user().claim("accountId", UUID.randomUUID().toString()), SECRET));
        assertEquals(ACCOUNT_ID, identity.accountId());
        assertFalse(identity.isService());
    }

    @Test
    void rejectsInvalidSignatureIssuerAudienceExpiryAndSubject() {
        assertRejected(sign(user(), "another-test-secret-for-hmac-32-bytes"));
        assertRejected(sign(user().issuer("auth"), SECRET));
        assertRejected(sign(user().audience().clear().add("board-service").and(), SECRET));
        assertRejected(sign(user().expiration(Date.from(NOW.minusSeconds(1))), SECRET));
        assertRejected(sign(user().subject("not-a-uuid"), SECRET));
        assertRejected(sign(user().subject("1-1-1-1-1"), SECRET));
        assertRejected(sign(user().subject(null), SECRET));
        assertRejected(sign(user().expiration(null), SECRET));
        assertRejected("not-a-jwt");
        assertRejected(user().compact());
    }

    @Test
    void verifiesAuthServiceIdentityAndScopes() {
        var identity = verifier.verify(sign(service().claim("scope", "profiles:create nicknames:read"), SECRET));
        assertTrue(identity.isService());
        assertTrue(identity.scopes().contains("profiles:create"));
        assertTrue(identity.scopes().contains("nicknames:read"));
    }

    @Test
    void verifiesModerationSelfSignedServiceIdentity() {
        var identity = verifier.verify(sign(moderation().claim("scope", "member-status:read"), SECRET));
        assertTrue(identity.isService());
        assertTrue(identity.grants("moderation-service", "member-status:read"));
        assertFalse(identity.grants("auth-service", "member-status:read"));
    }

    @Test
    void moderationIssuerCannotSignUserOrOtherServiceTokens() {
        assertRejected(sign(user().issuer("moderation-service"), SECRET));
        assertRejected(sign(service().issuer("moderation-service"), SECRET));
        assertRejected(sign(user().issuer(null), SECRET));
        assertRejected(sign(moderation().audience().clear().add("moderation-service").and(), SECRET));
    }

    @Test
    void requiresIssuedAtAndShortLifetimeForServiceTokens() {
        assertRejected(sign(service().issuedAt(null), SECRET));
        assertRejected(sign(service().issuedAt(Date.from(NOW.plusSeconds(1))), SECRET));
        assertRejected(sign(service().expiration(Date.from(NOW.plusSeconds(61))), SECRET));
        assertRejected(sign(moderation().issuedAt(null), SECRET));
        assertRejected(sign(moderation().expiration(Date.from(NOW.plusSeconds(61))), SECRET));
        assertRejected(sign(moderation().expiration(Date.from(NOW.minusSeconds(1))), SECRET));
        assertThrows(IllegalStateException.class, () -> new InternalTokenVerifier("short"));
    }

    private static JwtBuilder user() {
        return Jwts.builder().issuer("gateway").audience().add("member-service").and()
                .subject(ACCOUNT_ID.toString()).issuedAt(Date.from(NOW)).expiration(Date.from(NOW.plusSeconds(60)));
    }

    private static JwtBuilder service() {
        return user().subject("auth-service");
    }

    private static JwtBuilder moderation() {
        return user().issuer("moderation-service").subject("moderation-service");
    }

    private static String sign(JwtBuilder builder, String secret) {
        return builder.signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private void assertRejected(String token) {
        assertThrows(RuntimeException.class, () -> verifier.verify(token));
    }
}
