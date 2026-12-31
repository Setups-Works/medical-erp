package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "GiftVoucherSaleRequest", description = "id: made by the screen, so a retry sells one voucher. Without expiresOn the business's usual time is used.")
public record GiftVoucherSaleRequest(@NotNull UUID id, UUID branchId, @NotBlank @Pattern(regexp = "^\\d{1,10}(\\.\\d{1,2})?$", message = "Enter an amount like 500 or 500.50.") String value,
        @NotBlank @Size(max = 10) String tender, @Size(max = 40) @Pattern(regexp = "^[^\\p{Cntrl}]*$") String reference, UUID partyId, @Size(max = 100) @Pattern(regexp = "^[^\\p{Cntrl}]*$") String recipient,
        LocalDate expiresOn) {
}
