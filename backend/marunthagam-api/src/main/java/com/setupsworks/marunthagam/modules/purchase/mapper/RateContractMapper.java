package com.setupsworks.marunthagam.modules.purchase.mapper;

import com.setupsworks.marunthagam.modules.purchase.domain.RateContract;
import com.setupsworks.marunthagam.modules.purchase.dto.response.RateContractResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface RateContractMapper {

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemCode", source = "item.code")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "agreedRate", source = "agreedRate", qualifiedByName = "plain")
    @Mapping(target = "discountPct", source = "discountPct", qualifiedByName = "plain")
    @Mapping(target = "schemeBuy", source = "schemeBuy", qualifiedByName = "plain")
    @Mapping(target = "schemeFree", source = "schemeFree", qualifiedByName = "plain")
    RateContractResponse toResponse(RateContract contract);
}
