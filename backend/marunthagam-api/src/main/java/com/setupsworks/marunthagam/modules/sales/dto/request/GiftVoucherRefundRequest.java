package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "GiftVoucherRefundRequest")
public record GiftVoucherRefundRequest(@NotBlank @Size(max = 10) String tender, @Size(max = 40) @Pattern(regexp = "^[^\\p{Cntrl}]*$") String reference,
        @NotBlank @Size(min = 3, max = 200) @Pattern(regexp = "^[^\\p{Cntrl}]*$") String reason) {
}
