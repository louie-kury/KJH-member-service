package com.kjh.member.follow.application.port.in;

import com.kjh.member.follow.application.domain.model.FollowDirection;
import java.util.UUID;

public interface ReadFollowUseCase {

    FollowPageResult list(UUID accountId, FollowDirection direction, int limit, String cursor);

    FollowCountsResult counts(UUID accountId);
}
