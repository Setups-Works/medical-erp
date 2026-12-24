package com.setupsworks.marunthagam.modules.payment.domain;

/** Where a customer payment stands. REVERSED is final; a cheque is CLEARED once the bank has paid it. */
public enum CustomerReceiptStatus {
    RECORDED, CLEARED, REVERSED
}
