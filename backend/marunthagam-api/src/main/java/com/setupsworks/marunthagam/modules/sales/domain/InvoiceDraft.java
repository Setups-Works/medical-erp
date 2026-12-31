package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * What an office invoice is made from: the invoice page's input, or what a sales order delivers ({@code salesOrderId}).
 * Amounts are the text as typed; {@code SalesInvoiceService} checks them.
 */
public record InvoiceDraft(UUID partyId, UUID branchId, String saleType, String paymentMode, String printTemplate, boolean compositionScheme,
        String tcsPct, String tcsAmount, String tdsPct, String tdsAmount, UUID pharmacistId, List<Line> lines, List<Charge> charges,
        UUID salesOrderId, Dispatch dispatch, UUID replacesDraftId) {

    /** An invoice a sales order delivers: no transport yet, and no earlier draft. */
    public InvoiceDraft(UUID partyId, UUID branchId, String saleType, String paymentMode, String printTemplate, boolean compositionScheme, String tcsPct,
            String tcsAmount, String tdsPct, String tdsAmount, UUID pharmacistId, List<Line> lines, List<Charge> charges, UUID salesOrderId) {
        this(partyId, branchId, saleType, paymentMode, printTemplate, compositionScheme, tcsPct, tcsAmount, tdsPct, tdsAmount, pharmacistId, lines, charges,
                salesOrderId, null, null);
    }

    /** How the goods travel, as typed (WHS-16). */
    public record Dispatch(String orderNo, LocalDate orderDate, String lrNo, LocalDate lrDate, UUID transporterId, String transporterName, String vehicleNo,
            Integer cases, String weightKg) {

        public boolean isEmpty() {
            return Stream.of(orderNo, lrNo, transporterName, vehicleNo, weightKg).allMatch(s -> s == null || s.isBlank())
                    && orderDate == null && lrDate == null && transporterId == null && cases == null;
        }
    }

    /**
     * {@code replacement}: the line replaces returned goods (RET-07); the combined distributor bill shows it in its own section.
     * {@code agreedRate}: the rate before GST a sales order already agreed; null = work it out. {@code orderFree}: the free goods of that
     * order line. {@code freeQty}: goods given free with this line; they become a line of their own.
     */
    public record Line(UUID itemId, UUID batchId, String qty, String discountPct, String cashDiscountPct, String specialDiscountPct,
            boolean replacement, BigDecimal agreedRate, UUID orderLineId, boolean orderFree, String freeQty) {

        public Line(UUID itemId, UUID batchId, String qty, String discountPct, String cashDiscountPct, String specialDiscountPct, boolean replacement,
                BigDecimal agreedRate, UUID orderLineId, boolean orderFree) {
            this(itemId, batchId, qty, discountPct, cashDiscountPct, specialDiscountPct, replacement, agreedRate, orderLineId, orderFree, null);
        }
    }

    /** One additional charge (DOC-06): the kind (invoice_charge_kind list) and the amount before GST. */
    public record Charge(String kind, String amount) {
    }
}
