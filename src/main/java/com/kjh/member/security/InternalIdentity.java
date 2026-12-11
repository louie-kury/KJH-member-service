package com.kjh.member.security;

import java.util.Set;
import java.util.UUID;

record InternalIdentity(UUID accountId, String service, Set<String> scopes) {

    boolean isService() {
        return accountId == null;
    }

    boolean grants(String service, String scope) {
        return service.equals(this.service) && scopes.contains(scope);
    }
}
