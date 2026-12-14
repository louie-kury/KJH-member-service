package com.kjh.member.profile.adapter.in.web;

import com.kjh.member.common.adapter.in.web.SuccessResponse;
import com.kjh.member.profile.adapter.in.web.docs.CheckProfileDocumentation;
import com.kjh.member.profile.adapter.in.web.docs.CreateProfileDocumentation;
import com.kjh.member.profile.adapter.in.web.docs.GetMemberProfileDocumentation;
import com.kjh.member.profile.adapter.in.web.docs.GetProfileDocumentation;
import com.kjh.member.profile.adapter.in.web.docs.MemberStatusDocumentation;
import com.kjh.member.profile.adapter.in.web.docs.NicknameAvailabilityDocumentation;
import com.kjh.member.profile.adapter.in.web.docs.PatchProfileDocumentation;
import com.kjh.member.profile.adapter.in.web.docs.WithdrawProfileDocumentation;
import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.port.in.CheckNicknameAvailabilityUseCase;
import com.kjh.member.profile.application.port.in.ManageProfileUseCase;
import com.kjh.member.profile.application.port.in.ReadMemberStatusUseCase;
import com.kjh.member.security.InternalTokenFilter;
import com.kjh.member.withdrawal.application.port.in.WithdrawMemberUseCase;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(
        name = "회원 프로필",
        description = "본인·다른 회원 프로필 조회, 본인 프로필 수정과 Auth 서비스 전용 프로필 API입니다."
)
public final class ProfileController {

    private final ManageProfileUseCase profiles;
    private final CheckNicknameAvailabilityUseCase nicknames;
    private final WithdrawMemberUseCase withdrawals;
    private final ReadMemberStatusUseCase statuses;

    public ProfileController(ManageProfileUseCase profiles, CheckNicknameAvailabilityUseCase nicknames,
            WithdrawMemberUseCase withdrawals, ReadMemberStatusUseCase statuses) {
        this.profiles = profiles;
        this.nicknames = nicknames;
        this.withdrawals = withdrawals;
        this.statuses = statuses;
    }

    @GetMapping("/api/members/me")
    @GetProfileDocumentation
    public SuccessResponse get(
            @Parameter(hidden = true) @RequestAttribute(InternalTokenFilter.ACCOUNT_ID_ATTRIBUTE) UUID accountId) {
        return new SuccessResponse(200, ProfileResponse.from(profiles.get(accountId)));
    }

    // Spring matches the literal /api/members/me first, so "me" never reaches this handler.
    @GetMapping("/api/members/{handle}")
    @GetMemberProfileDocumentation
    public SuccessResponse getByHandle(@PathVariable String handle) {
        return new SuccessResponse(200, ProfileResponse.from(profiles.get(ProfileWebMapper.handle(handle))));
    }

    @PatchMapping("/api/members/me")
    @PatchProfileDocumentation
    public SuccessResponse patch(
            @Parameter(hidden = true) @RequestAttribute(InternalTokenFilter.ACCOUNT_ID_ATTRIBUTE) UUID accountId,
            @RequestBody Map<String, Object> body) {
        return new SuccessResponse(200, ProfileResponse.from(
                profiles.update(accountId, ProfileWebMapper.changes(body))));
    }

    // shortcut: legacy clients need this route; remove after the frontend /me rollout is complete.
    @Hidden
    @PatchMapping("/api/members/{handle}")
    public SuccessResponse patchByHandle(
            @RequestAttribute(InternalTokenFilter.ACCOUNT_ID_ATTRIBUTE) UUID accountId,
            @PathVariable String handle, @RequestBody Map<String, Object> body) {
        if (!profiles.get(ProfileWebMapper.handle(handle)).accountId().equals(accountId)) {
            throw new ProfileException(ProfileException.Reason.FORBIDDEN);
        }
        return patch(accountId, body);
    }

    @PostMapping("/api/internal/profiles/{accountId}")
    @CreateProfileDocumentation
    public ResponseEntity<SuccessResponse> create(
            @PathVariable String accountId, @RequestBody Map<String, Object> body) {
        UUID uuid = ProfileWebMapper.accountId(accountId);
        Nickname nickname = ProfileWebMapper.initialNickname(body);
        Handle handle = ProfileWebMapper.initialHandle(uuid, body);
        if (!profiles.create(uuid, handle, nickname)) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.status(201).body(new SuccessResponse(201,
                new ProfileResponse(uuid, handle.value(), nickname.value(), null, null)));
    }

    @DeleteMapping("/api/internal/profiles/{accountId}")
    @WithdrawProfileDocumentation
    public ResponseEntity<Void> withdraw(@PathVariable String accountId) {
        withdrawals.withdraw(ProfileWebMapper.accountId(accountId));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/internal/profiles/{accountId}")
    @CheckProfileDocumentation
    public ResponseEntity<Void> exists(@PathVariable String accountId) {
        profiles.get(ProfileWebMapper.accountId(accountId));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/internal/members/{accountId}/status")
    @MemberStatusDocumentation
    public SuccessResponse status(@PathVariable String accountId) {
        return new SuccessResponse(200,
                Map.of("status", statuses.status(ProfileWebMapper.accountId(accountId)).name()));
    }

    @GetMapping("/api/internal/nicknames/availability")
    @NicknameAvailabilityDocumentation
    public SuccessResponse nicknameAvailability(@RequestParam String nickname) {
        return new SuccessResponse(200,
                Map.of("available", nicknames.isAvailable(ProfileWebMapper.nickname(nickname))));
    }
}
