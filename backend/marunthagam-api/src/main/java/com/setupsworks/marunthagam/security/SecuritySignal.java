package com.setupsworks.marunthagam.security;

import java.util.UUID;

/**
 * Something a security rule may care about (SEC-07): a failed sign-in, a rotated refresh token that came back, a
 * token of one realm used on the other. Published as a Spring event by the code that sees it; the platform module
 * stores it and the detection job counts it. Carries no secret: never put a password, token, e-mail or mobile number
 * in {@code detail} (the platform module redacts as a second line of defence).
 */
public record SecuritySignal(String kind, UUID tenantId, UUID userId, String ip, String detail) {

    public static final String LOGIN_FAILED = "LOGIN_FAILED";
    public static final String TOKEN_REUSE = "TOKEN_REUSE";
    public static final String CROSS_REALM = "CROSS_REALM";
}
