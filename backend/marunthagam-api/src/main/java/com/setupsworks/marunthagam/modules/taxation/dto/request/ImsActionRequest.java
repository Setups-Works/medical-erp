package com.setupsworks.marunthagam.modules.taxation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "ImsActionRequest")
public record ImsActionRequest(@NotBlank @Pattern(regexp = "[0-9]{2}[A-Z0-9]{13}") String gstin,
        @NotBlank @Size(max = 40) String invoiceNo,
        @NotNull @Pattern(regexp = "NONE|ACCEPTED|REJECTED|PENDING") String action,
        @Size(max = 200) String remarks) {
}
