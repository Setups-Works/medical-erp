package com.setupsworks.marunthagam.modules.party.api;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

/**
 * The refusal every module gives when a write targets a supplier or customer that was merged into another (Party
 * merge, PTY-31): 409 {@code PARTY_MERGED}. A merged party stays readable; nothing about it changes any more.
 */
public final class MergedParty {

    private MergedParty() {
    }

    public static MarunthagamException refusal() {
        return new MarunthagamException(ErrorKind.CONFLICT, "PARTY_MERGED",
                "This supplier or customer was merged into another one and can no longer be changed.");
    }
}
