package com.kjh.member.profile.application.domain.service;

import com.kjh.member.common.StoreTransactions;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.MemberStatus;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.domain.model.ProfileMedia;
import com.kjh.member.profile.application.port.in.CheckNicknameAvailabilityUseCase;
import com.kjh.member.profile.application.port.in.ManageProfileUseCase;
import com.kjh.member.profile.application.port.in.ReadMemberStatusUseCase;
import com.kjh.member.profile.application.port.out.ProfileMediaPort;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public final class ProfileService
        implements ManageProfileUseCase, CheckNicknameAvailabilityUseCase, ReadMemberStatusUseCase {

    private final ProfileStorePort profiles;
    private final ProfileMediaPort media;
    private final OutboxStorePort outbox;
    private final StoreTransactions transactions;
    private final Clock clock;

    @Autowired
    public ProfileService(ProfileStorePort profiles, ProfileMediaPort media, OutboxStorePort outbox,
            StoreTransactions transactions) {
        this(profiles, media, outbox, transactions, Clock.systemUTC());
    }

    ProfileService(ProfileStorePort profiles, ProfileMediaPort media, OutboxStorePort outbox,
            StoreTransactions transactions, Clock clock) {
        this.profiles = profiles;
        this.media = media;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Override
    public boolean create(UUID accountId, Handle handle, Nickname nickname) {
        return transactions.execute(() -> {
            boolean created = profiles.createIfAbsent(accountId, handle, nickname);
            if (created) {
                outbox.append(snapshotEvent("member.profile.created",
                        new Profile(accountId, handle.value(), nickname.value(), null, null)));
            }
            return created;
        });
    }

    @Override
    public Profile get(UUID accountId) {
        return profiles.find(accountId).orElseThrow(ProfileService::notFound);
    }

    @Override
    public Profile get(Handle handle) {
        return profiles.findByHandle(handle)
                .orElseThrow(() -> new ProfileException(ProfileException.Reason.MEMBER_NOT_FOUND));
    }

    @Override
    public MemberStatus status(UUID accountId) {
        return profiles.findStatus(accountId)
                .orElseThrow(() -> new ProfileException(ProfileException.Reason.MEMBER_NOT_FOUND));
    }

    @Override
    public Profile update(UUID accountId, ProfileChanges changes) {
        // The media call stays outside the transaction; if it fails nothing is stored and the old photo remains.
        UUID mediaId = changes.profileMediaId();
        ProfileMedia linked = mediaId == null ? null : media.link(accountId, mediaId);
        return transactions.execute(() -> {
            // Reading inside the transaction makes the comparison see exactly the state this update replaces.
            Profile before = profiles.find(accountId).orElseThrow(ProfileService::notFound);
            ProfileMedia previous = before.profileMedia();
            UUID releasedAttachmentId = null;
            if (changes.profileMediaPresent() && previous != null && !previous.mediaId().equals(mediaId)) {
                // Legacy lookup is read-only and follows this transaction's snapshot, including conflict retries.
                releasedAttachmentId = Objects.requireNonNull(previous.attachmentId() != null ? previous.attachmentId()
                        : media.attachmentId(accountId, previous.mediaId()), "Previous attachment UUID is required");
            }
            Profile after = profiles.update(accountId, changes, linked).orElseThrow(ProfileService::notFound);
            if (!after.equals(before)) {
                outbox.append(snapshotEvent("member.profile.updated", after));
            }
            if (releasedAttachmentId != null) {
                Instant releasedAt = clock.instant().truncatedTo(ChronoUnit.MILLIS);
                outbox.append(OutboxEvent.create("member.photo.released", accountId,
                        Map.of("attachmentId", releasedAttachmentId.toString(), "releasedAt", releasedAt.toString()),
                        releasedAt));
            }
            return after;
        });
    }

    @Override
    public boolean isAvailable(Nickname nickname) {
        return !profiles.nicknameExists(nickname);
    }

    private OutboxEvent snapshotEvent(String eventType, Profile profile) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("nickname", profile.nickname());
        payload.put("statusMessage", profile.statusMessage());
        ProfileMedia photo = profile.profileMedia();
        payload.put("profileMediaId", photo == null ? null : photo.mediaId().toString());
        return OutboxEvent.create(eventType, profile.accountId(), payload, clock.instant());
    }

    private static ProfileException notFound() {
        return new ProfileException(ProfileException.Reason.PROFILE_NOT_FOUND);
    }
}
