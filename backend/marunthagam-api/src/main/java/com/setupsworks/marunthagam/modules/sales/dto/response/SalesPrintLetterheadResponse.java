package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code billStatement}: what the law makes a composition dealer print on a bill of supply; null on any other bill. */
@Schema(name = "SalesPrintLetterhead")
public record SalesPrintLetterheadResponse(String companyName, String tradeName, String gstin, String companyAddress,
        String companyPhone, String companyEmail, String branchAddress, String branchPhone, String billStatement) {
}
