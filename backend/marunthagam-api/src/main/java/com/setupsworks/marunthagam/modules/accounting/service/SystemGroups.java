package com.setupsworks.marunthagam.modules.accounting.service;

import java.util.List;

/** System codes of the ledger groups the services look ledgers up by; names can be changed, codes cannot. */
final class SystemGroups {

    static final String CASH = "CASH_IN_HAND";
    static final String BANK = "BANK_ACCOUNTS";
    static final List<String> MONEY = List.of(CASH, BANK);
    static final String STOCK = "STOCK_IN_HAND";
    static final String SALES = "SALES_ACCOUNTS";

    private SystemGroups() {
    }
}
