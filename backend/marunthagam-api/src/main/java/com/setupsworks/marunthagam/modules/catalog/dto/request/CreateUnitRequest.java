package com.setupsworks.marunthagam.modules.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Limits follow unit (V202612012100): code 1–10 letters or digits (spaces around it are trimmed, stored upper-case),
 * name 1–200 with no control characters.
 */
@Schema(name = "NewUnitRequest")
public record CreateUnitRequest(
        @NotBlank @Pattern(regexp = CODE, message = CODE_MESSAGE) String code,
        @NotBlank @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        @NotNull Boolean allowsDecimal) {

    static final String CODE = "\\s*[A-Za-z0-9]{1,10}\\s*";
    static final String CODE_MESSAGE = "Use 1 to 10 letters or digits.";
}
