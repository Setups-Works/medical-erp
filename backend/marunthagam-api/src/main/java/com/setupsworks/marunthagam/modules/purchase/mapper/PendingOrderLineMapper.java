package com.setupsworks.marunthagam.modules.purchase.mapper;

import com.setupsworks.marunthagam.modules.purchase.dto.response.PendingOrderLineResponse;
import com.setupsworks.marunthagam.modules.purchase.repository.OpenOrderLineRepository.OpenLine;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface PendingOrderLineMapper {

    @Mapping(target = "orderedQty", source = "orderedQty", qualifiedByName = "three")
    @Mapping(target = "receivedQty", source = "receivedQty", qualifiedByName = "three")
    @Mapping(target = "pendingQty", source = "pendingQty", qualifiedByName = "three")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "four")
    PendingOrderLineResponse toResponse(OpenLine line);
}
