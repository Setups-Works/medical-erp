package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "GiftVoucherExtendRequest")
public record GiftVoucherExtendRequest(@NotNull LocalDate expiresOn, @NotBlank @Size(min = 3, max = 200) @Pattern(regexp = "^[^\\p{Cntrl}]*$") String reason) {
}
