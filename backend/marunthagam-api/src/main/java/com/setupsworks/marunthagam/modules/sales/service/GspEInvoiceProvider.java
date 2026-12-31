package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Map;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.sales.domain.GspConnection;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** e-Invoices through the business's GSP / IRP account (INT-01). Reads the IRP's own answer fields: Irn, AckNo, AckDt, SignedQRCode. */
@Component
class GspEInvoiceProvider implements EInvoiceProvider {

    private static final DateTimeFormatter ACK = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final GspClient client;
    private final Clock clock;
    private final JsonMapper json;

    GspEInvoiceProvider(GspClient client, Clock clock, JsonMapper json) {
        this.json = json;
        this.client = client;
        this.clock = clock;
    }

    @Override
    public String code() {
        return "GSP";
    }

    @Override
    public Receipt generate(String sellerGstin, String docNo, String financialYear, String payload) {
        GspConnection c = client.connection();
        JsonNode a = client.post(c, c.getEinvoiceUrl(), payload);
        String irn = a.path("Irn").asString("");
        String ack = a.path("AckNo").asString("");
        String qr = a.path("SignedQRCode").asString("");
        if (!irn.matches("[0-9a-fA-F]{64}") || ack.isBlank() || qr.isBlank()) {
            throw client.failed("The provider's answer had no IRN, acknowledgement number or signed QR.");
        }
        client.ok();
        return new Receipt(irn, ack, portalTime(a.path("AckDt").asString("")), qr);
    }

    /** The portal's cancel call: Irn, CnlRsn (1 duplicate, 2 data entry mistake, 3 order cancelled, 4 others) and CnlRem (R-77). */
    @Override
    public java.time.Instant cancel(String irn, String reasonCode, String remark) {
        GspConnection c = client.connection();
        if (c.getCancelUrl() == null) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "GSP_NOT_CONNECTED", "Add the provider's cancel address on the Integrations page.");
        }
        String reason = switch (reasonCode) {
            case "DUPLICATE" -> "1";
            case "DATA_ENTRY" -> "2";
            case "ORDER_CANCELLED" -> "3";
            default -> "4";
        };
        JsonNode a = client.post(c, c.getCancelUrl(), json.writeValueAsString(Map.of("Irn", irn, "CnlRsn", reason, "CnlRem", remark)));
        if (!irn.equalsIgnoreCase(a.path("Irn").asString("")) || a.path("CancelDate").asString("").isBlank()) {
            throw client.failed("The provider's answer did not say the e-invoice was cancelled.");
        }
        client.ok();
        return portalTime(a.path("CancelDate").asString());
    }

    private java.time.Instant portalTime(String text) {
        try {
            return LocalDateTime.parse(text, ACK).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        } catch (DateTimeParseException e) {
            return clock.instant();
        }
    }
}
