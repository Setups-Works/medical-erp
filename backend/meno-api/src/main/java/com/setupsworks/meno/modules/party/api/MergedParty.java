package com.setupsworks.meno.modules.party.api;

import com.setupsworks.meno.common.error.MenoException;

import org.springframework.http.HttpStatus;

/**
 * The refusal every module gives when a write targets a supplier or customer that was merged into another (Party
 * merge, PTY-31): 409 {@code PARTY_MERGED}. A merged party stays readable; nothing about it changes any more.
 */
public final class MergedParty {

    private MergedParty() {
    }

    public static MenoException refusal() {
        return new MenoException(HttpStatus.CONFLICT, "PARTY_MERGED",
                "This supplier or customer was merged into another one and can no longer be changed.");
    }
}
