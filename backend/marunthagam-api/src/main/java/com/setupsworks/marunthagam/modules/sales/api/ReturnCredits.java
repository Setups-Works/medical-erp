package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * The value of an exchanged return, kept for the customer's next bill (POS-12). It is a voucher that came from a credit note, so any counter of the
 * company can take it by its code, for a walk-in customer too.
 */
public interface ReturnCredits {

    /** {@code code} is as good as cash: show it only to someone who may post returns. */
    record Credit(UUID voucherId, String code, String last4, BigDecimal value, BigDecimal balance, LocalDate expiresOn) {
    }

    record NewCredit(UUID branchId, UUID creditNoteId, String creditNoteNo, BigDecimal value, UUID partyId, LocalDate on) {
    }

    /** Inside the transaction that posts the credit note. */
    Credit hold(UUID tenantId, NewCredit credit);

    Optional<Credit> ofCreditNote(UUID tenantId, UUID creditNoteId);
}
