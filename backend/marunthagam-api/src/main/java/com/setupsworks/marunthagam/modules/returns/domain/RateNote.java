package com.setupsworks.marunthagam.modules.returns.domain;

import java.time.Instant;
import java.util.UUID;

/** What a rate note is on both sides: a credit note to a customer or a debit note to a supplier. */
public interface RateNote {

    UUID getId();

    ReturnPlace getPlace();

    String getDocNo();

    Enum<?> getStatus();

    long getVersion();

    /** It keeps the time it was posted. */
    void cancel(String why, UUID by, Instant now);
}
