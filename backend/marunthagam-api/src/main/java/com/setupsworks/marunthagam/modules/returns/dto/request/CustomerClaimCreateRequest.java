package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaimRules;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Limits follow customer_claim (V202612191400); the number of lines is configuration, checked in the service. */
@Schema(name = "CustomerClaimCreateRequest")
public record CustomerClaimCreateRequest(
        @NotNull UUID customerId,
        @Schema(description = "Leave out when you work at one branch only") UUID branchId,
        @NotNull @Size(min = 1, max = 30) @Schema(description = "A code from the claim types in /options, e.g. SHORT_SUPPLY")
        String claimType,
        @Size(max = CustomerClaimRules.INVOICE_REF_MAX) @Schema(description = "The customer's bill the claim is about") String invoiceRef,
        @Schema(description = "The date on the customer's bill; required for a breakage return, never after today") java.time.LocalDate invoiceDate,
        @Size(max = SupplierClaimRules.NOTES_MAX) String notes,
        @NotEmpty @Valid List<CustomerClaimLineRequest> lines) {
}
