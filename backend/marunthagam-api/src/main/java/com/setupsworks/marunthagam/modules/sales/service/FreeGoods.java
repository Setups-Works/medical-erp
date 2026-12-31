package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailTotalsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceLineResponse;

/**
 * An invoice as people read it: free goods stand in the Free figure of the medicine they came with. The records keep them as a
 * line of their own right after it (same batch, 100% discount), which stock and returns count. Their worth is in both the
 * gross and the discount, so it leaves both and the net stays. {@code freeGoods.ts} in the web app does the same on screen.
 */
final class FreeGoods {

    private static final BigDecimal ALL = new BigDecimal("100");

    private FreeGoods() {
    }

    /** The lines to print, and what the free goods among them were worth. */
    record Lines(List<SalesInvoiceLineResponse> lines, BigDecimal worth) {
    }

    static Lines onTheirLines(List<SalesInvoiceLineResponse> stored) {
        List<SalesInvoiceLineResponse> lines = new ArrayList<>();
        BigDecimal worth = BigDecimal.ZERO;
        SalesInvoiceLineResponse paid = null;
        for (SalesInvoiceLineResponse l : stored) {
            if (paid != null && givenAway(l) && sameBatch(paid, l)) {
                lines.set(lines.size() - 1, withFree(paid, number(paid.freeQty()).add(number(l.qty())).toPlainString()));
                worth = worth.add(number(l.discount()));
                paid = null;
            } else {
                lines.add(l);
                paid = givenAway(l) ? null : l;
            }
        }
        return new Lines(List.copyOf(lines), worth);
    }

    static SalesInvoiceDetailTotalsResponse without(BigDecimal worth, SalesInvoiceDetailResponse inv) {
        SalesInvoiceDetailTotalsResponse t = inv.totals();
        if (worth.signum() == 0) {
            return t;
        }
        return new SalesInvoiceDetailTotalsResponse(number(t.gross()).subtract(worth).toPlainString(), number(t.discount()).subtract(worth).toPlainString(),
                t.taxable(), t.cgst(), t.sgst(), t.igst(), t.cess(), t.tax(), t.roundOff(), t.net());
    }

    private static boolean givenAway(SalesInvoiceLineResponse l) {
        return number(l.discountPct()).compareTo(ALL) == 0;
    }

    private static boolean sameBatch(SalesInvoiceLineResponse a, SalesInvoiceLineResponse b) {
        return Objects.equals(a.itemId(), b.itemId()) && Objects.equals(a.batchNo(), b.batchNo()) && Objects.equals(a.expiryDate(), b.expiryDate());
    }

    private static SalesInvoiceLineResponse withFree(SalesInvoiceLineResponse l, String freeQty) {
        return new SalesInvoiceLineResponse(l.id(), l.lineNo(), l.itemId(), l.itemName(), l.batchNo(), l.expiryDate(), l.qty(), freeQty, l.mrp(), l.rate(),
                l.discountPct(), l.discount(), l.gstRate(), l.taxable(), l.cgst(), l.sgst(), l.igst(), l.lineTotal(), l.hsnCode());
    }

    private static BigDecimal number(String text) {
        return text == null || text.isBlank() ? BigDecimal.ZERO : new BigDecimal(text);
    }
}
