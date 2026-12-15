package com.kjh.member.profile.adapter.out.mongo;

import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileMedia;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("profiles")
record ProfileDocument(
        @Id String id, String handle, String handleKey, String nickname, String nicknameKey,
        String statusMessage, Media profileMedia, Instant withdrawnAt) {

    Profile toProfile() {
        return new Profile(UUID.fromString(id), handle, nickname, statusMessage,
                profileMedia == null ? null : profileMedia.toProfileMedia());
    }

    // Stores the media UUID as a string, matching how profile ids are stored.
    record Media(String mediaId, String attachmentId, String fileName, String contentType, long fileSize,
            String fileUrl) {

        static Media from(ProfileMedia media) {
            return media == null ? null : new Media(media.mediaId().toString(),
                    media.attachmentId() == null ? null : media.attachmentId().toString(), media.fileName(),
                    media.contentType(), media.fileSize(), media.fileUrl());
        }

        ProfileMedia toProfileMedia() {
            return new ProfileMedia(UUID.fromString(mediaId),
                    attachmentId == null ? null : UUID.fromString(attachmentId), fileName, contentType,
                    fileSize, fileUrl);
        }
    }
}
