package com.setupsworks.marunthagam.modules.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The whole set of values; the branch can't change. Limits as in {@link CreateRackRequest}. */
@Schema(name = "RackUpdateRequest")
public record UpdateRackRequest(
        @NotBlank @Pattern(regexp = CreateRackRequest.CODE, message = CreateRackRequest.CODE_MESSAGE) String code,
        @NotBlank @Size(max = 80) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String note,
        @NotNull Boolean active) {
}
