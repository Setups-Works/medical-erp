package com.setupsworks.marunthagam.common.error;

import org.springframework.http.HttpStatus;

/**
 * Business error returned to the client as RFC 9457 Problem Details.
 * {@code code} is the stable {@code MODULE_REASON} value listed in the module's AGENTS.md,
 * e.g. {@code AUTH_INVALID_CREDENTIALS}. The message must be safe to show to the user.
 */
public class MarunthagamException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public MarunthagamException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    /** The form services use, so the business layer names no HTTP class. */
    public MarunthagamException(ErrorKind kind, String code, String message) {
        this(statusOf(kind), code, message);
    }

    private static HttpStatus statusOf(ErrorKind kind) {
        return switch (kind) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case RULE_VIOLATION -> HttpStatus.UNPROCESSABLE_ENTITY;
            case VERSION_REQUIRED -> HttpStatus.PRECONDITION_REQUIRED;
            case TOO_MANY_REQUESTS -> HttpStatus.TOO_MANY_REQUESTS;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            case PROVIDER_FAILED -> HttpStatus.BAD_GATEWAY;
        };
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    private final java.util.Map<String, Object> properties = new java.util.LinkedHashMap<>();

    /** Extra Problem Details member, e.g. which check failed. Never put secrets or personal data here. */
    public MarunthagamException setProperty(String name, Object value) {
        properties.put(name, value);
        return this;
    }

    public java.util.Map<String, Object> properties() {
        return java.util.Collections.unmodifiableMap(properties);
    }
}
