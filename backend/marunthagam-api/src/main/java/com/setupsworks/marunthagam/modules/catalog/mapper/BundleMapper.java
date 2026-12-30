package com.setupsworks.marunthagam.modules.catalog.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.catalog.domain.Bundle;
import com.setupsworks.marunthagam.modules.catalog.domain.BundleLine;
import com.setupsworks.marunthagam.modules.catalog.domain.BundleRules;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BundleResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemBundlesResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface BundleMapper {

    @Mapping(target = "components", source = "lines")
    BundleResponse toResponse(Bundle bundle);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "itemCode", source = "item.code")
    @Mapping(target = "itemActive", source = "item.active")
    @Mapping(target = "itemDiscontinued", source = "item.discontinued")
    BundleResponse.Component toComponent(BundleLine line);

    ItemBundlesResponse.Use toUse(Bundle bundle);

    default String qty(BigDecimal value) {
        return BundleRules.qtyText(value);
    }
}
