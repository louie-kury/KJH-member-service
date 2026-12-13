package com.kjh.member.follow.application.port.in;

import com.kjh.member.profile.application.domain.model.Handle;
import java.util.UUID;

public interface ManageFollowUseCase {

    // handle must name the follower (else FORBIDDEN); both handles must exist (else MEMBER_NOT_FOUND).
    // Returns false if already following; the request still succeeds.
    boolean follow(UUID followerId, Handle handle, Handle targetHandle);

    // Same handle checks as follow. Returns false if already unfollowed; the request still succeeds.
    boolean unfollow(UUID followerId, Handle handle, Handle targetHandle);
}
