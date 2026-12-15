package com.kjh.member.profile.application.domain.model;

import java.util.UUID;

// Media details captured when the photo is linked, so profile reads never call the media service.
public record ProfileMedia(UUID mediaId, UUID attachmentId, String fileName, String contentType, long fileSize,
        String fileUrl) {}
