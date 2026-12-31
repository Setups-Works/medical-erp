package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow brand (V202612011800): name 1–120, no control characters. */
@Schema(name = "NewBrandRequest")
public record CreateBrandRequest(
        @NotBlank @Size(max = 120) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        UUID manufacturerId,
        UUID marketerId) {
}
