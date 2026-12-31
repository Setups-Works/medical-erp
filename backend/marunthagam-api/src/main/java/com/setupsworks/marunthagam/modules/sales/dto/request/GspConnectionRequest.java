package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "GspConnectionRequest")
public record GspConnectionRequest(@NotBlank(message = "Enter the e-invoice address.") @Size(max = 500) String einvoiceUrl, @Size(max = 500) String ewayUrl,
        @NotBlank(message = "Enter the header the key goes in.") @Size(max = 60) @Pattern(regexp = "^[A-Za-z][A-Za-z0-9-]*$", message = "Use letters, digits and -.") String authHeader,
        @Size(max = 2000) @Pattern(regexp = "^[^\\p{Cntrl}]*$") String key,
        @Size(max = 500) String cancelUrl, @Size(max = 6, message = "Give up to 6 more headers.") List<@NotNull @Valid GspHeaderRequest> extraHeaders) {
}
