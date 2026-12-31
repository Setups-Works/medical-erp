package com.setupsworks.marunthagam.modules.tenancy.api;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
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

    /**
     * The series a computer numbers its own offline documents from (POS-15), one per type and financial year touching
     * {@code from} to {@code to}. A missing one is made with the next free prefix, but only where the branch itself has an
     * active series of that type. Switched off by the owner on /admin/number-series: left out. No permission check.
     */
    List<DeviceSeries> forDevice(UUID branchId, UUID deviceId, Collection<String> docTypes, LocalDate from, LocalDate to);

    /**
     * Records a number a computer already printed, so it is never given out again. 422 {@code TENANCY_DEVICE_NUMBER_INVALID}
     * when it is not of that computer's series for the year. Runs in the caller's transaction.
     */
    IssuedNumber issued(UUID branchId, String docType, UUID fyId, UUID deviceId, String number);

    /** The next number is {@code start} followed by {@code nextValue} padded with zeros to {@code padding} digits. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "OfflineNumberSeries")
    record DeviceSeries(String docType, LocalDate from, LocalDate to, String start, int padding, long nextValue) {
    }

    /** {@code number} is what prints on the document, e.g. {@code AM/26-27/000001}; {@code sequence} is its serial. */
    record IssuedNumber(UUID seriesId, String number, long sequence) {
    }
}
