package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.HeldBillRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow held_bill (V202612083000); the number of lines is configuration, checked in the service. */
@Schema(name = "HeldBillHoldRequest")
public record HeldBillHoldRequest(
        @Schema(description = "Leave out when you work at one branch only") UUID branchId,
        @Size(max = HeldBillRules.LABEL_MAX) @Pattern(regexp = HeldBillRules.NO_CONTROL,
                message = HeldBillRules.NO_CONTROL_MESSAGE) @Schema(description = "e.g. Counter 2 / lady in red") String label,
        @Schema(description = "A customer or retailer of the business; leave out for a walk-in") UUID partyId,
        @Size(max = HeldBillRules.CUSTOMER_NAME_MAX) @Pattern(regexp = HeldBillRules.NO_CONTROL,
                message = HeldBillRules.NO_CONTROL_MESSAGE) @Schema(description = "A walk-in's name; ignored when partyId is sent") String customerName,
        @Size(max = HeldBillRules.NOTES_MAX) @Pattern(regexp = HeldBillRules.NO_CONTROL,
                message = HeldBillRules.NO_CONTROL_MESSAGE) String notes,
        @NotEmpty @Valid List<HeldBillLineRequest> lines) {
}
