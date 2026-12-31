package com.setupsworks.marunthagam.modules.pricing.mapper;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.setupsworks.marunthagam.modules.pricing.domain.PriceList;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceListResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceRateResponse;
import com.setupsworks.marunthagam.modules.pricing.repository.PriceListItemRepository.RateLine;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: the count and the medicine's names are looked up by the service. */
@Mapper
public interface PriceListMapper {

    PriceListResponse toResponse(PriceList list, long items);

    @Mapping(target = "itemId", source = "item")
    @Mapping(target = "itemCode", source = "code")
    @Mapping(target = "itemName", source = "name")
    PriceRateResponse toRate(RateLine line);

    /** At least two decimals, up to the four a rate can have: "12.50", "12.3456". */
    default String rate(BigDecimal v) {
        return v == null ? null
                : v.setScale(Math.max(2, v.stripTrailingZeros().scale()), RoundingMode.HALF_UP).toPlainString();
    }
}
