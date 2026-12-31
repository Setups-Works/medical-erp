package com.setupsworks.marunthagam.modules.sales.domain;

/** Actions of the details page. Share is split by channel (POS-11 WhatsApp and SMS). */
public enum InvoiceAction {
    REPRINT("Only a posted invoice can be printed. A cancelled invoice is reversed by its credit note."),
    SHARE_WHATSAPP("Only a posted invoice with a named customer can be sent."),
    SHARE_SMS("Only a posted invoice with a named customer can be sent."),
    CANCEL("Only a posted invoice can be cancelled, by a sales return.");

    private final String reason;

    InvoiceAction(String reason) {
        this.reason = reason;
    }

    /** What to do instead when it can't be done. */
    public String reason() {
        return reason;
    }
}
