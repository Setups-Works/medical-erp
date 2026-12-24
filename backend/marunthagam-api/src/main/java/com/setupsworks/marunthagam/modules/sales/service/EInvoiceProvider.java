package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Instant;

/**
 * The invoice registration portal (IRP) as seen by Marunthagam (WHS-06): give it the invoice in the e-invoice JSON schema, get back the IRN, the
 * acknowledgement and the signed QR. A provider is chosen by the tenant setting {@code einvoice.provider}. Only the built-in TEST provider exists in
 * this repository; a real GSP / IRP adapter is one more class implementing this port, configured with the business's own portal account (outside the repo).
 */
public interface EInvoiceProvider {

    /** The code of the {@code einvoice_provider} list this adapter answers to. */
    String code();

    /** The portal's answer for one invoice. */
    record Receipt(String irn, String ackNo, Instant ackAt, String signedQr) {
    }

    /** {@code sellerGstin}, {@code docNo} and {@code financialYear} identify the invoice (the IRN is a hash of them); {@code payload} is the e-invoice JSON. */
    Receipt generate(String sellerGstin, String docNo, String financialYear, String payload);
}
