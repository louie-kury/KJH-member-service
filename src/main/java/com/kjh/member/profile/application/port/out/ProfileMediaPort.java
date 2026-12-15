package com.kjh.member.profile.application.port.out;

import com.kjh.member.profile.application.domain.model.ProfileMedia;
import java.util.UUID;

public interface ProfileMediaPort {

    // Asks the media service to verify ownership, upload completion and MEMBER_PROFILE usage, then prepare the link.
    // Throws ProfileException INVALID_PROFILE_MEDIA for a rejected reference and SERVICE_UNAVAILABLE for outages.
    ProfileMedia link(UUID accountId, UUID mediaId);

    // Resolves the existing connection for profiles stored before attachment ids were captured.
    UUID attachmentId(UUID accountId, UUID mediaId);
}
