package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.SalesOrder;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderLine;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesOrderDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesOrderLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesOrderSummaryResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface SalesOrderMapper {

    @Mapping(target = "subtotal", source = "subtotal", qualifiedByName = "rate")
    SalesOrderSummaryResponse toSummary(SalesOrder order);

    @Mapping(target = "subtotal", source = "subtotal", qualifiedByName = "rate")
    @Mapping(target = "creditExposure", source = "creditExposure", qualifiedByName = "rate")
    SalesOrderDetailResponse toDetail(SalesOrder order);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "quantity")
    @Mapping(target = "freeQty", source = "freeQty", qualifiedByName = "quantity")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "rate")
    @Mapping(target = "discountPct", source = "discountPct", qualifiedByName = "amount")
    @Mapping(target = "amount", source = "amount", qualifiedByName = "rate")
    SalesOrderLineResponse toLine(SalesOrderLine line);
}
