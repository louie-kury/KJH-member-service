package com.kjh.member.profile.application.domain.model;

public final class ProfileException extends RuntimeException {

    public enum Reason {
        PROFILE_NOT_FOUND, MEMBER_NOT_FOUND, NICKNAME_ALREADY_EXISTS, HANDLE_ALREADY_EXISTS, EMPTY_PATCH,
        INVALID_PROFILE_MEDIA, FORBIDDEN, SERVICE_UNAVAILABLE
    }

    private final Reason reason;

    public ProfileException(Reason reason) {
        this.reason = reason;
    }

    public ProfileException(Reason reason, Throwable cause) {
        super(cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
