package com.agriledger.common;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class DomainError extends ResponseStatusException {
    public DomainError(HttpStatus status, String message) {
        super(status, message);
    }

    public static DomainError invalid(String message) { return new DomainError(HttpStatus.BAD_REQUEST, message); }
    public static DomainError missing(String message) { return new DomainError(HttpStatus.NOT_FOUND, message); }
    public static DomainError conflict(String message) { return new DomainError(HttpStatus.CONFLICT, message); }
    public static DomainError forbidden() { return new DomainError(HttpStatus.FORBIDDEN, "Owner access is required."); }
}
