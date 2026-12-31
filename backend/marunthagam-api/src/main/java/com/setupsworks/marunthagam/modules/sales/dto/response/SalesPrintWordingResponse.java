package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** The wording the business set in Settings (group Printing): header lines, terms, bank details, declaration. */
@Schema(name = "SalesPrintWording")
public record SalesPrintWordingResponse(String headerLines, String terms, String bankDetails, String declaration) {
}
