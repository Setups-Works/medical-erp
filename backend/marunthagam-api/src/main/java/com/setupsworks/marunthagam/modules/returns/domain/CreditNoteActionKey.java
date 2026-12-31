package com.setupsworks.marunthagam.modules.returns.domain;

/** What a person may look for on the credit note page. Raising and settling are done on the sales return. */
public enum CreditNoteActionKey {
    NEW_CREDIT_NOTE("A credit note is raised by posting a sales return."),
    REFUND("The settlement is chosen when the sales return is posted."),
    ADJUST_OUTSTANDING("The settlement is chosen when the sales return is posted."),
    CARRY_FORWARD("The settlement is chosen when the sales return is posted."),
    PRINT("Open a posted credit note and choose Print.");

    private final String reason;

    CreditNoteActionKey(String reason) {
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
