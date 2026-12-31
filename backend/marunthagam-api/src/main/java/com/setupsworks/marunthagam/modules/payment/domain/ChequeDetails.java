package com.setupsworks.marunthagam.modules.payment.domain;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** The cheque a payment or receipt was made with: all three, or no cheque at all. */
@Embeddable
public record ChequeDetails(
        @Column(name = "cheque_no", updatable = false) String chequeNo,
        @Column(name = "cheque_date", updatable = false) LocalDate chequeDate,
        @Column(name = "cheque_bank", updatable = false) String chequeBank) {
}
