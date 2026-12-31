package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.domain.BundleRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The whole set of values. Limits as in {@link CreateBundleRequest}. */
@Schema(name = "BundleUpdateRequest")
public record UpdateBundleRequest(
        @NotBlank @Size(max = BundleRules.NAME_MAX) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        @Size(max = 40) @Pattern(regexp = CreateBundleRequest.CODE, message = BundleRules.CODE_MESSAGE) String code,
        @Size(max = 60) @Pattern(regexp = CreateBundleRequest.BARCODE, message = BundleRules.BARCODE_MESSAGE) String barcode,
        @NotNull Boolean active,
        @NotNull @Size(max = 200) List<@Valid @NotNull BundleComponentRequest> components) {
}
