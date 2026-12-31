package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Limits follow rack (V202612051100): code 1–20 letters, digits, hyphens or slashes (spaces around it are trimmed, stored
 * upper-case), name 1–80, note up to 200, no control characters.
 */
@Schema(name = "NewRackRequest")
public record CreateRackRequest(
        @NotNull UUID branchId,
        @NotBlank @Pattern(regexp = CODE, message = CODE_MESSAGE) String code,
        @NotBlank @Size(max = 80) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String note) {

    static final String CODE = "\\s*[A-Za-z0-9/-]{1,20}\\s*";
    static final String CODE_MESSAGE = "Use 1 to 20 letters, digits, hyphens or slashes.";
}
