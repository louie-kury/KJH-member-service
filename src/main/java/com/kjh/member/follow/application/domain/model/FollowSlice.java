package com.kjh.member.follow.application.domain.model;

import java.util.List;

public record FollowSlice(List<Follow> relationships, String nextCursor) {

    public FollowSlice {
        relationships = List.copyOf(relationships);
    }
}
