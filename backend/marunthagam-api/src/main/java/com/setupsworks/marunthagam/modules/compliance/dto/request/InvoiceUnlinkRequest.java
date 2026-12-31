package com.setupsworks.marunthagam.modules.compliance.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param reason why the link was wrong; must not name the patient */
@Schema(name = "InvoiceUnlinkRequest")
public record InvoiceUnlinkRequest(@NotBlank @Size(min = 3, max = 200) String reason) {
}
