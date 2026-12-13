package com.kjh.member.follow.application.port.in;

import com.kjh.member.follow.application.domain.model.FollowDirection;
import com.kjh.member.profile.application.domain.model.Handle;

public interface ReadFollowUseCase {

    FollowPageResult list(Handle handle, FollowDirection direction, int limit, String cursor);

    FollowCountsResult counts(Handle handle);
}
