package com.kjh.member.follow.application.port.out;

import com.kjh.member.follow.application.domain.model.Follow;
import java.util.UUID;

public interface FollowStorePort {

    // Returns false when the pair already exists, preserving its original creation time.
    boolean createIfAbsent(Follow follow);

    // Returns false when the pair is already absent. Other relationships are preserved.
    boolean delete(UUID followerId, UUID followingId);
}
