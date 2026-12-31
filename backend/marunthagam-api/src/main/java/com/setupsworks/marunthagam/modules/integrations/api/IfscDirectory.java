package com.setupsworks.marunthagam.modules.integrations.api;

import java.util.Optional;

/**
 * Port to an online IFSC directory (PLT-22 online lookup, ADR-0027). Only the IFSC is ever sent (never the account
 * number, the holder's name or whose account it is). Used when an IFSC isn't in Marunthagam's own list, so bank forms still
 * fill the bank and branch.
 */
public interface IfscDirectory {

    /**
     * The branch behind this IFSC (upper case, already shape-checked); empty when the directory doesn't know it.
     * Throws {@link IfscLookupException} when the directory can't be reached.
     */
    Optional<BankBranch> branch(String ifsc);

    /** Name of the active provider ("razorpay", "none"). */
    String source();

    /** One bank branch as the directory spells it; anything but the bank and branch may be null. */
    record BankBranch(String bank, String branch, String address, String city, String district, String state) {
    }

    /** The directory didn't answer (timeout, error, unreadable): callers fall back to manual entry and don't cache. */
    class IfscLookupException extends RuntimeException {

        public IfscLookupException(String message) {
            super(message);
        }
    }
}
