package com.setupsworks.marunthagam.modules.purchase.domain;

/** An emailed bill waits for a person, became a draft invoice, or was set aside. */
public enum InboxBillStatus {
    NEEDS_REVIEW, DRAFTED, DISMISSED
}
