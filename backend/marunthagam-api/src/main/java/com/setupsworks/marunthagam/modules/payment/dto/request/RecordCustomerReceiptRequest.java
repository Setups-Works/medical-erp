package com.setupsworks.marunthagam.modules.payment.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow customer_receipt (V202612201000); the invoice count limit is configuration, checked in the service. */
@Schema(name = "RecordCustomerReceiptRequest")
public record RecordCustomerReceiptRequest(
        @NotNull UUID customerId,
        @NotNull UUID branchId,
        @NotNull LocalDate receiptDate,
        @NotNull @Pattern(regexp = SettlementText.MONEY, message = SettlementText.MONEY_MESSAGE) String amount,
        @NotBlank @Pattern(regexp = "[A-Z0-9]{1,10}") String modeCode,
        @Size(max = 200) @Pattern(regexp = SettlementText.NO_CONTROL) String reference,
        @Size(max = 40) @Pattern(regexp = SettlementText.NO_CONTROL) String chequeNo,
        LocalDate chequeDate,
        @Size(max = 100) @Pattern(regexp = SettlementText.NO_CONTROL) String chequeBank,
        @Valid @Size(max = 1000) List<Allocation> allocations) {

    @Schema(name = "CustomerReceiptAllocationRequest")
    public record Allocation(
            @NotNull UUID invoiceId,
            @NotNull @Pattern(regexp = SettlementText.MONEY, message = SettlementText.MONEY_MESSAGE) String amount) {
    }
}
