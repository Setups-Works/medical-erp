package com.setupsworks.marunthagam.modules.party.service;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

/** The refusals every party resource shares. */
final class PartyErrors {

    private PartyErrors() {
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "PARTY_NOT_FOUND",
                "This supplier or customer doesn't exist.");
    }

    static MarunthagamException conflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    static MarunthagamException invalid(String code, String message) {
        return new MarunthagamException(ErrorKind.INVALID, code, message);
    }

    static MarunthagamException refused(String code, String message) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, code, message);
    }
}
