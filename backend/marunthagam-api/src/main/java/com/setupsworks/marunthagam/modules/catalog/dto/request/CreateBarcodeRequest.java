package com.setupsworks.marunthagam.modules.catalog.dto.request;

import com.setupsworks.marunthagam.modules.catalog.domain.BarcodeRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** One barcode as typed or scanned; shape rules match the Zod schema {@code barcodeForm}. */
@Schema(name = "BarcodeRequest")
public record CreateBarcodeRequest(@NotBlank(message = BarcodeRules.REQUIRED_MESSAGE) @Size(max = 60)
        @Pattern(regexp = BarcodeRules.CODE, message = BarcodeRules.CODE_MESSAGE) String code) {
}
