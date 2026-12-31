package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.domain.BundleRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A blank code or barcode is allowed and stored as none. */
@Schema(name = "NewBundleRequest")
public record CreateBundleRequest(
        @NotBlank @Size(max = BundleRules.NAME_MAX) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        @Size(max = 40) @Pattern(regexp = CODE, message = BundleRules.CODE_MESSAGE) String code,
        @Size(max = 60) @Pattern(regexp = BARCODE, message = BundleRules.BARCODE_MESSAGE) String barcode,
        @NotNull @Size(max = 200) List<@Valid @NotNull BundleComponentRequest> components) {

    static final String CODE = "\\s*(" + BundleRules.CODE_PATTERN + ")?\\s*";
    static final String BARCODE = "\\s*(" + BundleRules.BARCODE_PATTERN + ")?\\s*";
}
