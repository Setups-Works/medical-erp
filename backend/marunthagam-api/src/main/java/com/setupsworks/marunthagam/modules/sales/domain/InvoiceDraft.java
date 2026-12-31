package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * What an office invoice is made from: the invoice page's input, or what a sales order delivers ({@code salesOrderId}).
 * Amounts are the text as typed; {@code SalesInvoiceService} checks them.
 */
public record InvoiceDraft(UUID partyId, UUID branchId, String saleType, String paymentMode, String printTemplate, boolean compositionScheme,
        String tcsPct, String tcsAmount, String tdsPct, String tdsAmount, UUID pharmacistId, List<Line> lines, List<Charge> charges,
        UUID salesOrderId) {

    /**
     * {@code replacement}: the line replaces returned goods (RET-07); the combined distributor bill shows it in its own section.
     * {@code agreedRate}: the rate before GST a sales order already agreed; null = work it out. {@code orderFree}: the free goods of that
     * order line.
     */
    public record Line(UUID itemId, UUID batchId, String qty, String discountPct, String cashDiscountPct, String specialDiscountPct,
            boolean replacement, BigDecimal agreedRate, UUID orderLineId, boolean orderFree) {
    }

    /** One additional charge (DOC-06): the kind (invoice_charge_kind list) and the amount before GST. */
    public record Charge(String kind, String amount) {
    }
}
