package com.setupsworks.marunthagam.modules.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow salt (V202612011600): name 1–150, no control characters. */
@Schema(name = "NewSaltRequest")
public record CreateSaltRequest(@NotBlank @Size(max = 150) @Pattern(regexp = "[^\\p{Cntrl}]*") String name) {
}
