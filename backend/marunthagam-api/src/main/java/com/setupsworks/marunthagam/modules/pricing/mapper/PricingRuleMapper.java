package com.setupsworks.marunthagam.modules.pricing.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.pricing.domain.CompanyDiscount;
import com.setupsworks.marunthagam.modules.pricing.domain.PriceRule;
import com.setupsworks.marunthagam.modules.pricing.dto.response.CompanyDiscountResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceRuleResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/** Copies fields only: the names are looked up by the service. */
@Mapper(uses = TwoDecimals.class)
public interface PricingRuleMapper {

    @Mapping(target = "pct", source = "rule.pct", qualifiedByName = "plain")
    PriceRuleResponse toResponse(PriceRule rule, String priceListName, String scopeName, String description);

    CompanyDiscountResponse toResponse(CompanyDiscount discount, String manufacturerName, String priceListName);

    /** Without trailing zeros: "20", "12.5". */
    @Named("plain")
    default String plain(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }
}
