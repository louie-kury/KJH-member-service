package com.kjh.member.profile.adapter.out.mongo;

import com.kjh.member.profile.application.domain.model.Profile;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("profiles")
record ProfileDocument(
        @Id String id, String nickname, String nicknameKey, String statusMessage, String profileImageUrl) {

    Profile toProfile() {
        return new Profile(UUID.fromString(id), nickname, statusMessage, profileImageUrl);
    }
}
