package com.setupsworks.marunthagam.modules.pricing.mapper;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyRules;
import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyScheme;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeState;
import com.setupsworks.marunthagam.modules.pricing.dto.response.FreeQtySchemeResponse;

import org.mapstruct.Mapper;

/** Copies fields only: the medicine's names are looked up by the service. */
@Mapper
public interface FreeQtySchemeMapper {

    FreeQtySchemeResponse toResponse(FreeQtyScheme scheme, String itemCode, String itemName, SchemeState state);

    default String qty(BigDecimal v) {
        return v == null ? null : v.setScale(FreeQtyRules.QTY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
