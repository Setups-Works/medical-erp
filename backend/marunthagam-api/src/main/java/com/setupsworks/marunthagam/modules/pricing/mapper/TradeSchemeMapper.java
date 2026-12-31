package com.setupsworks.marunthagam.modules.pricing.mapper;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyRules;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeState;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeScheme;
import com.setupsworks.marunthagam.modules.pricing.dto.response.TradeSchemeResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/** Copies fields only: the names are looked up by the service. */
@Mapper(uses = TwoDecimals.class)
public interface TradeSchemeMapper {

    @Mapping(target = "freeQty", source = "scheme.freeQty", qualifiedByName = "qty")
    TradeSchemeResponse toResponse(TradeScheme scheme, String itemName, String partyName, String freeItemName,
            SchemeState state);

    @Named("qty")
    default String qty(BigDecimal v) {
        return v == null ? null : v.setScale(FreeQtyRules.QTY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
