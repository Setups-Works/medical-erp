package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "CreateInvoiceRequest")
public record SalesInvoiceCreateRequest(UUID partyId, @NotNull(message = "Choose a branch.") UUID branchId,
        @NotNull(message = "Choose the pharmacist on duty.") UUID pharmacistId,
        @NotBlank(message = "Choose the sale type.") @Size(max = 10) String saleType,
        @Size(max = 50) String paymentMode,
        @NotBlank(message = "Choose a print template.") @Size(max = 30) String printTemplate,
        boolean compositionScheme,
        @Size(max = 12) String tcsPct,
        @Size(max = 12) String tcsAmount,
        @Size(max = 12) String tdsPct,
        @Size(max = 12) String tdsAmount,
        @NotEmpty(message = "Add at least one line.") @Size(max = 500) List<@Valid SalesInvoiceLineRequest> lines,
        @Size(max = 10) List<@Valid InvoiceChargeRequest> charges,
        @Schema(description = "The buyer's order, transport and load, printed on a wholesale invoice; may be filled in later instead.") @Valid WholesaleDispatchRequest dispatch,
        @Schema(description = "The draft this one takes the place of; it is removed in the same step.") UUID replacesDraftId) {
}
