package com.setupsworks.marunthagam.modules.identity.api;

import java.util.List;
import java.util.UUID;

/**
 * Login protection (SEC-13). Called by sign-in after the password is right: it remembers the device and the network, tells the person (and the business's security people) when one is new, and, when the
 * business switched the step-up on and the person has a passkey, asks for the passkey before any token is issued. Runs before the tenant is known (the caller passes the account).
 */
public interface LoginProtection {

    /** The passkey challenge a risky sign-in must answer. */
    record StepUp(UUID challengeId, String challenge, String rpId, List<String> credentialIds, long timeoutSeconds) {
    }

    /** Records the sign-in and returns the step-up challenge when one is needed; null lets the sign-in go on. */
    StepUp assess(LoginAccount account, String ip, String userAgent);

    /** Holds a refresh to the business's idle and total session limits (PLT-35); throws a 401 MarunthagamException when it is past one. {@code startedAt} is when the sign-in began, {@code lastUsedAt} when it was last used. */
    void enforceSessionLimits(UUID tenantId, java.time.Instant startedAt, java.time.Instant lastUsedAt);

    /** The business's idle limit in minutes (0 = none), for a client that locks itself. */
    int idleMinutes(UUID tenantId);

    /** Checks the passkey's answer to a step-up; returns the account to sign in. Throws a 401 MarunthagamException when it does not hold. */
    LoginAccount verifyStepUp(UUID challengeId, String credentialId, String clientData, String authenticatorData, String signature);
}
