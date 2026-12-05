package com.kjh.member.security;

import java.util.Set;
import java.util.UUID;

record InternalIdentity(UUID accountId, Set<String> scopes) {

    boolean isService() {
        return accountId == null;
    }
}
