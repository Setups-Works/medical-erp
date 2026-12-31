package com.setupsworks.marunthagam.modules.sales.domain;

/** Where an e-way bill is: its data is ready, the portal gave a number, or it no longer counts. */
public enum EwayBillStatus {
    PREPARED, GENERATED, CANCELLED
}
