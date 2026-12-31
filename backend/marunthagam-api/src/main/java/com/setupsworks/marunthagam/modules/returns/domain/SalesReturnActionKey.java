package com.setupsworks.marunthagam.modules.returns.domain;

/**
 * The things a person can do on the sales returns page. NEW_RETURN (a draft against a posted invoice) needs
 * returns.sales.manage; EXCHANGE is the same return settled by a credit for the next bill, so it also needs
 * sales.bill.create.
 */
public enum SalesReturnActionKey {
    NEW_RETURN("You don't have permission to make a sales return."),
    EXCHANGE("You need permission to make sales returns and bills for an exchange.");

    private final String reason;

    SalesReturnActionKey(String reason) {
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
