package com.kjh.member.profile.application.domain.model;

import java.util.UUID;

public record Profile(UUID accountId, String nickname, String statusMessage, ProfileMedia profileMedia) {}
