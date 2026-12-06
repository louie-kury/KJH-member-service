package com.kjh.member.follow.application.port.in;

import java.util.UUID;

public interface ManageFollowUseCase {

    // Both profiles must exist. Returns false if already following; the request still succeeds.
    boolean follow(UUID followerId, UUID followingId);

    // Returns false if already unfollowed; the request still succeeds.
    boolean unfollow(UUID followerId, UUID followingId);
}
