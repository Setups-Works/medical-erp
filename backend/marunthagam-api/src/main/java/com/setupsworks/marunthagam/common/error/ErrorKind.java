package com.setupsworks.marunthagam.common.error;

/**
 * What went wrong, in business terms. Services throw {@link MarunthagamException} with one of these and stay free of
 * HTTP; {@link MarunthagamException#status()} gives the web layer the matching status code.
 */
public enum ErrorKind {
    /** The request is understood but a value in it is not acceptable. */
    INVALID,
    /** The signed-in person may not do this. */
    FORBIDDEN,
    /** It doesn't exist, or it belongs to another tenant. */
    NOT_FOUND,
    /** It clashes with what is already stored: a taken name, a stale version, the wrong state. */
    CONFLICT,
    /** The values are fine on their own, but a business rule refuses them. */
    RULE_VIOLATION,
    /** The caller must say which version they are changing (If-Match). */
    VERSION_REQUIRED,
    /** Asked too often; the same request can work later. */
    TOO_MANY_REQUESTS,
    /** A service outside Marunthagam is off or down. */
    UNAVAILABLE,
    /** A service outside Marunthagam refused the call or gave no usable answer. */
    PROVIDER_FAILED
}
