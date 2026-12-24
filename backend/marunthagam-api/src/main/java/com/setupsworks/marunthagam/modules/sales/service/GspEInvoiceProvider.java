package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

import com.setupsworks.marunthagam.modules.sales.repository.GspStore.Connection;

import tools.jackson.databind.JsonNode;

import org.springframework.stereotype.Component;

/** e-Invoices through the business's GSP / IRP account (INT-01). Reads the IRP's own answer fields: Irn, AckNo, AckDt, SignedQRCode. */
@Component
class GspEInvoiceProvider implements EInvoiceProvider {

    private static final DateTimeFormatter ACK = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final GspClient client;
    private final Clock clock;

    GspEInvoiceProvider(GspClient client, Clock clock) {
        this.client = client;
        this.clock = clock;
    }

    @Override
    public String code() {
        return "GSP";
    }

    @Override
    public Receipt generate(String sellerGstin, String docNo, String financialYear, String payload) {
        Connection c = client.connection();
        JsonNode a = client.post(c, c.einvoiceUrl(), payload);
        String irn = a.path("Irn").asString("");
        String ack = a.path("AckNo").asString("");
        String qr = a.path("SignedQRCode").asString("");
        if (!irn.matches("[0-9a-fA-F]{64}") || ack.isBlank() || qr.isBlank()) {
            throw client.failed("The provider's answer had no IRN, acknowledgement number or signed QR.");
        }
        client.ok();
        return new Receipt(irn, ack, ackAt(a.path("AckDt").asString("")), qr);
    }

    private java.time.Instant ackAt(String text) {
        try {
            return LocalDateTime.parse(text, ACK).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        } catch (DateTimeParseException e) {
            return clock.instant();
        }
    }
}
