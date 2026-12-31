package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.ServiceItem;
import com.setupsworks.marunthagam.modules.sales.dto.response.ServiceItemResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface ServiceItemMapper {

    @Mapping(target = "rate", source = "rate", qualifiedByName = "amount")
    @Mapping(target = "gstRate", source = "gstRate", qualifiedByName = "plain")
    ServiceItemResponse toResponse(ServiceItem item);
}
