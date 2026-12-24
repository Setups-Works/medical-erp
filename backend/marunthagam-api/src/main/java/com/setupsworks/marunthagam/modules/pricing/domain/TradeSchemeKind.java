package com.setupsworks.marunthagam.modules.pricing.domain;

/** The closed list of trade-scheme kinds (ck_trade_scheme_kind): a code list of the data model, not a business option. */
public enum TradeSchemeKind {
    /** A scheme discount % on one medicine's line (PRC-05). */
    ITEM_PERCENT,
    /** Spend at least X (on one medicine or on the bill) and get Y % off (PRC-10). */
    VALUE_PERCENT,
    /** Spend at least X and get a quantity of a medicine free (PRC-10). */
    VALUE_FREE_GOODS
}
