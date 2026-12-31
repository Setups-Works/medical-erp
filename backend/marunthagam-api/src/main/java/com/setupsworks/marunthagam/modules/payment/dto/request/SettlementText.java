package com.setupsworks.marunthagam.modules.payment.dto.request;

/** Patterns the payment and receipt requests share. */
final class SettlementText {

    static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    static final String MONEY = "[0-9]{1,14}(\\.[0-9]{1,4})?";
    static final String MONEY_MESSAGE = "Use an amount with up to 4 decimals, like 1250.50.";

    private SettlementText() {
    }
}
