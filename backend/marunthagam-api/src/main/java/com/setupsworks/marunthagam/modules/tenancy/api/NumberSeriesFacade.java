package com.setupsworks.marunthagam.modules.tenancy.api;

import java.util.UUID;

/**
 * Hands out document numbers from the number series set up on /admin/number-series (PLT-05). A module that posts a
 * document (invoice, purchase, return, note, receipt) calls {@link #next} for the current tenant inside the same
 * transaction that saves the document: the number is then committed or rolled back together with it, so a failed
 * document gives its number back and no gaps appear (CALCULATIONS.md §20).
 */
public interface NumberSeriesFacade {

    /**
     * Takes the next number of the series for this branch, document type and financial year (and device, null for
     * the branch's own series). One atomic update locks the series row until the caller's transaction ends, so
     * concurrent callers get distinct, consecutive numbers.
     *
     * <p>Must run inside a transaction (otherwise {@code IllegalTransactionStateException}). Business errors, all 409:
     * {@code TENANCY_NUMBER_SERIES_MISSING} (no such series), {@code TENANCY_NUMBER_SERIES_INACTIVE},
     * {@code TENANCY_NUMBER_SERIES_EXHAUSTED} (the padding has no more digits).
     */
    IssuedNumber next(UUID branchId, String docType, UUID fyId, UUID deviceId);

    /** {@code number} is what prints on the document, e.g. {@code AM/26-27/000001}; {@code sequence} is its serial. */
    record IssuedNumber(UUID seriesId, String number, long sequence) {
    }
}
