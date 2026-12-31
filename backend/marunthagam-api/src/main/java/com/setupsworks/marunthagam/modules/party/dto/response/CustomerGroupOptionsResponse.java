package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;

import com.setupsworks.marunthagam.modules.party.api.PriceLists.PriceListRef;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code priceLists}: the active ones. */
@Schema(name = "GroupOptions")
public record CustomerGroupOptionsResponse(List<GroupTypeOption> types, List<PriceListRef> priceLists) {

    @Schema(name = "GroupType")
    public record GroupTypeOption(String code, String label) {
    }
}
