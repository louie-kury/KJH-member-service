package com.kjh.member.follow.adapter.in.web;

import com.kjh.member.common.adapter.in.web.SuccessResponse;
import com.kjh.member.follow.adapter.in.web.docs.FollowDocumentation;
import com.kjh.member.follow.adapter.in.web.docs.UnfollowDocumentation;
import com.kjh.member.follow.application.port.in.ManageFollowUseCase;
import com.kjh.member.security.InternalTokenFilter;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(
        name = "회원 팔로우",
        description = "로그인한 회원의 팔로우 관계를 관리합니다."
)
public final class FollowController {

    private final ManageFollowUseCase follows;

    public FollowController(ManageFollowUseCase follows) {
        this.follows = follows;
    }

    @PostMapping(value = "/api/members/me/following/{accountId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @FollowDocumentation
    public SuccessResponse follow(
            @Parameter(hidden = true) @RequestAttribute(InternalTokenFilter.ACCOUNT_ID_ATTRIBUTE) UUID followerId,
            @PathVariable String accountId) {
        follows.follow(followerId, FollowWebMapper.accountId(accountId));
        return new SuccessResponse(200, new FollowResponse(true));
    }

    @DeleteMapping(value = "/api/members/me/following/{accountId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @UnfollowDocumentation
    public SuccessResponse unfollow(
            @Parameter(hidden = true) @RequestAttribute(InternalTokenFilter.ACCOUNT_ID_ATTRIBUTE) UUID followerId,
            @PathVariable String accountId) {
        follows.unfollow(followerId, FollowWebMapper.accountId(accountId));
        return new SuccessResponse(200, new FollowResponse(false));
    }
}
