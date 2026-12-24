package com.setupsworks.marunthagam.modules.identity.api;

import java.util.List;
import java.util.UUID;

/**
 * Counter PIN (PLT-10), as far as the sign-in module needs it: who at this business can be switched to, and whether a PIN is right. Always for the tenant of the request, so a person of another business is the same
 * as one who doesn't exist. The PIN hash, the attempt counter and the lockout stay inside identity.
 */
public interface CounterPins {

    record Person(UUID userId, String fullName) {
    }

    /** Active people of this business who have a PIN and may use it, by name. */
    List<Person> people();

    /** Checks the PIN, counts a wrong one and applies the lockout. */
    Result verify(UUID userId, String pin);

    sealed interface Result {
        /** Wrong PIN, no PIN, or not a person of this business: callers can't tell which. */
        record Invalid() implements Result { }

        record Locked() implements Result { }

        record Disabled() implements Result { }

        /** The person has a passkey, or their role must have one: they sign in with their password and passkey. */
        record NotAllowed() implements Result { }

        record Ok(LoginAccount account) implements Result { }
    }
}
