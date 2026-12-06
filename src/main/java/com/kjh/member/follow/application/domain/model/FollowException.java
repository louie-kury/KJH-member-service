package com.kjh.member.follow.application.domain.model;

public final class FollowException extends RuntimeException {

    public enum Reason {
        SELF_FOLLOW, MEMBER_NOT_FOUND, SERVICE_UNAVAILABLE
    }

    private final Reason reason;

    public FollowException(Reason reason) {
        this.reason = reason;
    }

    public FollowException(Reason reason, Throwable cause) {
        super(cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
