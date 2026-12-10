package com.kjh.member.follow.adapter.out.mongo;

import com.kjh.member.follow.application.domain.model.Follow;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

// pendingUntil and pendingToken exist only until the relationship is confirmed; the TTL index removes unconfirmed pairs.
@Document("follows")
record FollowDocument(@Id String id, String followerId, String followingId, Instant createdAt, Instant pendingUntil,
        String pendingToken) {

    Follow toFollow() {
        return new Follow(UUID.fromString(followerId), UUID.fromString(followingId), createdAt);
    }
}
