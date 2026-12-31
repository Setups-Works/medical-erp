package com.setupsworks.marunthagam.modules.sales.domain;

/** What can be done with an invoice from the list, and what to do instead when it can't. */
public enum InvoiceListAction {
    REPRINT("Only a posted invoice can be printed. A cancelled invoice is reversed by its credit note."),
    SHARE("Open the invoice and print it, or save the print as a PDF to share."),
    CANCEL("A posted invoice is never cancelled. Make a sales return: posting it raises the credit note.");

    private final String reason;

    InvoiceListAction(String reason) {
        this.reason = reason;
    }

    /** What to do instead when it can't be done. */
    public String reason() {
        return reason;
    }
}
