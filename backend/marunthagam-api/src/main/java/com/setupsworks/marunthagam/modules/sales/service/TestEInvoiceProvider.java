package com.setupsworks.marunthagam.modules.sales.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.stereotype.Component;

/**
 * The built-in TEST provider: makes an IRN the way the e-invoice schema defines it (SHA-256 of the seller's GSTIN, the document type, the document number
 * and the financial year, in hexadecimal: 64 characters) and a QR text that says it is a test. It never talks to the government, so the IRN is not registered anywhere and
 * the invoice is NOT a valid e-invoice; it exists so the flow can be tried and tested without a portal account.
 */
@Component
class TestEInvoiceProvider implements EInvoiceProvider {

    private final Clock clock;

    TestEInvoiceProvider(Clock clock) {
        this.clock = clock;
    }

    @Override
    public String code() {
        return "TEST";
    }

    @Override
    public Receipt generate(String sellerGstin, String docNo, String financialYear, String payload) {
        String irn = sha256(sellerGstin + "INV" + docNo + financialYear);
        String ack = new java.math.BigInteger(irn.substring(0, 12), 16).toString().substring(0, 12);
        String qr = Base64.getEncoder().encodeToString(("TEST-ONLY {\"SellerGstin\":\"" + sellerGstin + "\",\"DocNo\":\"" + docNo + "\",\"DocTyp\":\"INV\",\"Irn\":\"" + irn + "\"}").getBytes(StandardCharsets.UTF_8));
        return new Receipt(irn, ack, clock.instant(), qr);
    }

    @Override
    public java.time.Instant cancel(String irn, String reasonCode, String remark) {
        return clock.instant();
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
