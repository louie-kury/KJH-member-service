package com.kjh.member.profile.adapter.in.web;

import com.kjh.member.profile.application.domain.model.Profile;
import java.util.UUID;

public record ProfileResponse(UUID accountId, String nickname, String statusMessage, String profileImageUrl) {

    static ProfileResponse from(Profile profile) {
        return new ProfileResponse(
                profile.accountId(), profile.nickname(), profile.statusMessage(), profile.profileImageUrl());
    }
}
