package com.kjh.member.follow.application.port.in;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record FollowPageResult(List<Member> items, String nextCursor) {

    public FollowPageResult {
        items = List.copyOf(items);
    }

    public record Member(UUID accountId, String handle, Instant createdAt, String nickname, String profileImageUrl) {}
}
