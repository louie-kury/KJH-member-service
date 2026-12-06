package com.kjh.member.follow.adapter.out.mongo;

import com.kjh.member.follow.application.domain.model.Follow;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("follows")
record FollowDocument(@Id String id, String followerId, String followingId, Instant createdAt) {

    Follow toFollow() {
        return new Follow(UUID.fromString(followerId), UUID.fromString(followingId), createdAt);
    }
}
