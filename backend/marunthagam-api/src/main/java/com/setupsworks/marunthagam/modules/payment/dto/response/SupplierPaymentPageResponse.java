package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SupplierPaymentPage")
public record SupplierPaymentPageResponse(List<SupplierPaymentSummaryResponse> items, Totals totals, int page, int size,
        long totalItems, int totalPages) {

    /** For the filter without its status. {@code paid} and {@code onAccount} leave reversed ones out. */
    @Schema(name = "SupplierPaymentTotals")
    public record Totals(long all, long recorded, long cleared, long reversed, String paid, String onAccount,
            long pendingClearanceCount, String pendingClearanceAmount) {
    }
}
