package com.kjh.member.profile.application.domain.model;

public enum MemberStatus {
    ACTIVE,
    WITHDRAWN,
    // Not stored in Member yet; returned once Auth syncs suspensions.
    SUSPENDED
}
