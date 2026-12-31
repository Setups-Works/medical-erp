package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** One more header the provider wants; without a value the saved one is kept. */
@Schema(name = "GspHeader")
public record GspHeaderRequest(@NotBlank(message = "Enter the header's name.") @Size(max = 60) @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_-]*$", message = "Use letters, digits, - and _.") String name,
        @Size(max = 500) @Pattern(regexp = "^[\\x20-\\x7E]*$", message = "Use plain letters, digits and signs.") String value) {
}
