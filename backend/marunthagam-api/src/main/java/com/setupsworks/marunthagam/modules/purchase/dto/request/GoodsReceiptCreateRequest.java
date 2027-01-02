package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

/** Limits follow goods_receipt (V202612031800); the number of lines is configuration, checked in the service. */
@Schema(name = "GoodsReceiptCreateRequest")
public record GoodsReceiptCreateRequest(
        @NotNull UUID supplierId,
        @Schema(description = "Leave out when you work at one branch only") UUID branchId,
        @Size(max = GoodsReceiptRules.CHALLAN_NO_MAX)
        @Schema(description = "The supplier's delivery challan or bill number") String challanNo,
        @Schema(description = "Not after today") LocalDate challanDate,
        @Size(max = GoodsReceiptRules.NOTES_MAX) String notes,
        @NotEmpty @Valid List<GoodsReceiptLineRequest> lines,
        @Size(max = 100, message = "Choose fewer purchase orders.")
        @Schema(description = "Issued orders of this supplier and branch that these goods are for; leave out for "
                + "a note without an order. The limit is in the options (maxOrders).") List<UUID> purchaseOrderIds) {
}
