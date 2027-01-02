package com.setupsworks.marunthagam.modules.purchase.dto.request;

import com.setupsworks.marunthagam.modules.purchase.domain.SupplierOfferRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "SupplierOfferLineRequest", description = "One line of the file. Decimal text; leave out what the list doesn't say")
public record SupplierOfferLineRequest(@Size(max = SupplierOfferRules.CODE_MAX) String code,
        @NotBlank @Size(max = SupplierOfferRules.NAME_MAX) String name,
        @Size(max = SupplierOfferRules.PACK_MAX) String packLabel,
        @Size(max = SupplierOfferRules.MAKER_MAX) String manufacturer, @NotBlank @Size(max = 11) String rate,
        @Size(max = 6) String discountPct, @Size(max = 9) String schemeBuy, @Size(max = 9) String schemeFree,
        @Size(max = 13) String stockQty) {
}
