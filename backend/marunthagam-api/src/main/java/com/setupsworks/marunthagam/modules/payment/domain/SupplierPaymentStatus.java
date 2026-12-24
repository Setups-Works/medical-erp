package com.setupsworks.marunthagam.modules.payment.domain;

/** Where a supplier payment stands. REVERSED is final; a cheque is CLEARED once the bank has paid it. */
public enum SupplierPaymentStatus {
    RECORDED, CLEARED, REVERSED
}
