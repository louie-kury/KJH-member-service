package com.kjh.member.follow.adapter.in.web;

import com.kjh.member.common.adapter.in.web.SuccessResponse;
import com.kjh.member.follow.adapter.in.web.docs.FollowCountsDocumentation;
import com.kjh.member.follow.adapter.in.web.docs.ListFollowersDocumentation;
import com.kjh.member.follow.adapter.in.web.docs.ListFollowingDocumentation;
import com.kjh.member.follow.application.domain.model.FollowDirection;
import com.kjh.member.follow.application.port.in.ReadFollowUseCase;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(
        name = "회원 팔로우",
        description = "로그인한 회원의 팔로우 관계를 관리합니다."
)
public final class FollowReadController {

    private final ReadFollowUseCase follows;

    public FollowReadController(ReadFollowUseCase follows) {
        this.follows = follows;
    }

    @GetMapping(value = "/api/members/{accountId}/followers", produces = MediaType.APPLICATION_JSON_VALUE)
    @ListFollowersDocumentation
    public SuccessResponse followers(@PathVariable String accountId,
            @RequestParam(defaultValue = "20") int limit, @RequestParam(required = false) String cursor) {
        return new SuccessResponse(200, FollowPageResponse.from(follows.list(FollowWebMapper.accountId(accountId),
                FollowDirection.FOLLOWERS, limit, cursor)));
    }

    @GetMapping(value = "/api/members/{accountId}/following", produces = MediaType.APPLICATION_JSON_VALUE)
    @ListFollowingDocumentation
    public SuccessResponse following(@PathVariable String accountId,
            @RequestParam(defaultValue = "20") int limit, @RequestParam(required = false) String cursor) {
        return new SuccessResponse(200, FollowPageResponse.from(follows.list(FollowWebMapper.accountId(accountId),
                FollowDirection.FOLLOWING, limit, cursor)));
    }

    @GetMapping(value = "/api/members/{accountId}/follow-counts", produces = MediaType.APPLICATION_JSON_VALUE)
    @FollowCountsDocumentation
    public SuccessResponse counts(@PathVariable String accountId) {
        return new SuccessResponse(200, follows.counts(FollowWebMapper.accountId(accountId)));
    }
}
