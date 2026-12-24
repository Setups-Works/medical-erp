package com.setupsworks.marunthagam.modules.payment.api;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Allocates a receipt to open invoices, CALCULATIONS.md section 13. Twin of {@code allocatePayment}. */
public final class PaymentAllocation {

    private PaymentAllocation() {
    }

    /** Tenant setting for the allocation order; only oldest-first is defined so far. */
    public enum Order { FIFO }

    public record OpenInvoice(String id, BigDecimal outstanding) {
    }

    public record Applied(String id, BigDecimal amount) {
    }

    public record Result(List<Applied> allocations, BigDecimal onAccount) {
    }

    /** Invoices must already be sorted oldest first; whatever is left over stays on account. */
    public static Result fifo(List<OpenInvoice> invoices, BigDecimal amount, Order order) {
        BigDecimal left = amount;
        List<Applied> applied = new ArrayList<>();
        for (OpenInvoice inv : invoices) {
            BigDecimal take = left.min(inv.outstanding());
            if (take.signum() > 0) {
                applied.add(new Applied(inv.id(), take.setScale(2, RoundingMode.HALF_UP)));
            }
            left = left.subtract(take);
        }
        return new Result(applied, left.setScale(2, RoundingMode.HALF_UP));
    }
}
