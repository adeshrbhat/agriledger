package com.agriledger.security;

import com.agriledger.common.DomainError;
import org.springframework.security.oauth2.jwt.Jwt;

public record Actor(long id, long farm, String role) {
    public static Actor from(Jwt token) {
        return new Actor(Long.parseLong(token.getSubject()), ((Number) token.getClaim("farm")).longValue(),
                token.getClaimAsString("role"));
    }

    public boolean owner() { return "OWNER".equals(role); }

    public void requireOwner() {
        if (!owner()) throw DomainError.forbidden();
    }
}
