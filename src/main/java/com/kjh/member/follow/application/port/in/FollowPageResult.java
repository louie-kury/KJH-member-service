package com.kjh.member.follow.application.port.in;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record FollowPageResult(List<Member> items, String nextCursor) {

    public FollowPageResult {
        items = List.copyOf(items);
    }

    public record Member(UUID accountId, Instant createdAt, String nickname, String profileImageUrl) {}
}
