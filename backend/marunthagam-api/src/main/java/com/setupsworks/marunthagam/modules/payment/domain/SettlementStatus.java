package com.setupsworks.marunthagam.modules.payment.domain;

/** Where a supplier payment or a customer receipt stands. REVERSED is final; a cheque is CLEARED once the bank paid it. */
public enum SettlementStatus {
    RECORDED, CLEARED, REVERSED
}
