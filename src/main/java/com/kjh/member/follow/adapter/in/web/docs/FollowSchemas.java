package com.kjh.member.follow.adapter.in.web.docs;

import com.kjh.member.follow.adapter.in.web.FollowPageResponse;
import com.kjh.member.follow.adapter.in.web.FollowResponse;
import com.kjh.member.follow.application.port.in.FollowCountsResult;
import io.swagger.v3.oas.annotations.media.Schema;

public final class FollowSchemas {

    private FollowSchemas() {}

    @Schema(requiredProperties = {"code", "data"})
    public record FollowResult(int code, FollowResponse data) {}

    @Schema(requiredProperties = {"code", "data"})
    public record FollowPageResult(int code, FollowPageResponse data) {}

    @Schema(requiredProperties = {"code", "data"})
    public record FollowCountsResponse(int code, FollowCountsResult data) {}
}
