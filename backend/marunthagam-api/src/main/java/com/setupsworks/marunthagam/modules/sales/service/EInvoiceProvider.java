package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Instant;

/**
 * The invoice registration portal (IRP) as seen by Marunthagam (WHS-06): give it the invoice in the e-invoice JSON schema, get back the IRN, the
 * acknowledgement and the signed QR. A provider is chosen by the tenant setting {@code einvoice.provider}. TEST never leaves the server;
 * GSP calls the business's own provider account.
 */
public interface EInvoiceProvider {

    /** The code of the {@code einvoice_provider} list this adapter answers to. */
    String code();

    /** The portal's answer for one invoice. */
    record Receipt(String irn, String ackNo, Instant ackAt, String signedQr) {
    }

    /** {@code sellerGstin}, {@code docNo} and {@code financialYear} identify the invoice (the IRN is a hash of them); {@code payload} is the e-invoice JSON. */
    Receipt generate(String sellerGstin, String docNo, String financialYear, String payload);

    /** Cancels an IRN; {@code reasonCode} is a code of the {@code einvoice_cancel_reason} list. Returns when the portal cancelled it, or refuses with the portal's reason. */
    Instant cancel(String irn, String reasonCode, String remark);
}
