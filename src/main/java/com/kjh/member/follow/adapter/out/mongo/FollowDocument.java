package com.kjh.member.follow.adapter.out.mongo;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("follows")
record FollowDocument(@Id String id, String followerId, String followingId, Instant createdAt) {
}
