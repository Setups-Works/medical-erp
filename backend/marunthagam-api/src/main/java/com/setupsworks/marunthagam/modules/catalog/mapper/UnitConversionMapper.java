package com.setupsworks.marunthagam.modules.catalog.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.catalog.domain.Unit;
import com.setupsworks.marunthagam.modules.catalog.domain.UnitConversion;
import com.setupsworks.marunthagam.modules.catalog.dto.response.UnitConversionResponse;

import org.mapstruct.Mapper;

@Mapper
public interface UnitConversionMapper {

    UnitConversionResponse toResponse(UnitConversion conversion);

    UnitConversionResponse.ConversionUnit toUnit(Unit unit);

    /** Exact text without trailing zeros: 10, 2.5, 100. */
    default String factor(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
