package com.kjh.member.follow.application.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FollowTest {

    @Test
    void rejectsSelfFollow() {
        UUID accountId = UUID.randomUUID();
        var exception = assertThrows(FollowException.class,
                () -> new Follow(accountId, accountId, Instant.now()));
        assertEquals(FollowException.Reason.SELF_FOLLOW, exception.reason());
    }

    @Test
    void requiresBothMembersAndCreationTime() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        assertThrows(NullPointerException.class, () -> new Follow(null, second, Instant.now()));
        assertThrows(NullPointerException.class, () -> new Follow(first, null, Instant.now()));
        assertThrows(NullPointerException.class, () -> new Follow(first, second, null));
    }
}
