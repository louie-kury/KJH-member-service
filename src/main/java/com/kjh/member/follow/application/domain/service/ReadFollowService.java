package com.kjh.member.follow.application.domain.service;

import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowDirection;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.port.in.FollowCountsResult;
import com.kjh.member.follow.application.port.in.FollowPageResult;
import com.kjh.member.follow.application.port.in.ReadFollowUseCase;
import com.kjh.member.follow.application.port.out.FollowStorePort;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public final class ReadFollowService implements ReadFollowUseCase {

    private final FollowStorePort follows;
    private final ProfileStorePort profiles;

    public ReadFollowService(FollowStorePort follows, ProfileStorePort profiles) {
        this.follows = follows;
        this.profiles = profiles;
    }

    @Override
    public FollowPageResult list(UUID accountId, FollowDirection direction, int limit, String cursor) {
        Objects.requireNonNull(direction, "direction");
        if (limit < 1 || limit > 100) {
            throw new FollowException(FollowException.Reason.INVALID_PAGE_SIZE);
        }
        requireProfile(accountId);
        var slice = follows.find(accountId, direction, limit, cursor);
        var ids = slice.relationships().stream().map(follow -> otherMember(follow, direction)).toList();
        var members = profiles.findAll(ids).stream().collect(Collectors.toMap(Profile::accountId, Function.identity()));
        var items = slice.relationships().stream().map(follow -> {
            UUID id = otherMember(follow, direction);
            Profile profile = members.get(id);
            // The follow API keeps its profileImageUrl field and fills it from the linked photo's fileUrl.
            String imageUrl = profile == null || profile.profileMedia() == null ? null : profile.profileMedia().fileUrl();
            return new FollowPageResult.Member(id, follow.createdAt(),
                    profile == null ? null : profile.nickname(), imageUrl);
        }).toList();
        return new FollowPageResult(items, slice.nextCursor());
    }

    @Override
    public FollowCountsResult counts(UUID accountId) {
        requireProfile(accountId);
        return new FollowCountsResult(follows.count(accountId, FollowDirection.FOLLOWERS),
                follows.count(accountId, FollowDirection.FOLLOWING));
    }

    private void requireProfile(UUID accountId) {
        Objects.requireNonNull(accountId, "accountId");
        if (profiles.find(accountId).isEmpty()) {
            throw new FollowException(FollowException.Reason.MEMBER_NOT_FOUND);
        }
    }

    private static UUID otherMember(Follow follow, FollowDirection direction) {
        return direction == FollowDirection.FOLLOWERS ? follow.followerId() : follow.followingId();
    }
}
