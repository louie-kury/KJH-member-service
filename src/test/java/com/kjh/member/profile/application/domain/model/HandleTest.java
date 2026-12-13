package com.kjh.member.profile.application.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class HandleTest {

    @Test
    void usesLoginIdForPasswordAccountsAndAccountIdForSocialAccounts() {
        UUID accountId = UUID.randomUUID();
        assertEquals("Caregiver01", Handle.of(accountId, "Caregiver01").value());
        assertEquals("caregiver01", Handle.of(accountId, "Caregiver01").key());
        assertEquals(accountId.toString(), Handle.of(accountId, null).value());
    }

    @Test
    void rejectsLoginIdsOutsideAuthFormat() {
        UUID accountId = UUID.randomUUID();
        for (String loginId : new String[] {"abc", "me", "a".repeat(21), "has space", "한글아이디", "deleted_x",
                UUID.randomUUID().toString()}) {
            assertThrows(IllegalArgumentException.class, () -> Handle.of(accountId, loginId), loginId);
        }
    }

    @Test
    void acceptsOnlyLoginIdOrCanonicalUuidValues() {
        new Handle("caregiver01");
        new Handle(UUID.randomUUID().toString().toUpperCase());
        for (String value : new String[] {"me", "abc", "1-1-1-1-1", "", "a/b"}) {
            assertThrows(IllegalArgumentException.class, () -> new Handle(value), value);
        }
        assertThrows(IllegalArgumentException.class, () -> new Handle(null));
    }
}
