package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "GiftVoucherCheckRequest")
public record GiftVoucherCheckRequest(@NotBlank @Size(max = 40) String code, UUID branchId) {
}
