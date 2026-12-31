package com.setupsworks.marunthagam.modules.sales.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallan;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanLine;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryChallanDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryChallanLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryChallanPendingLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryChallanSummaryResponse;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanRepository.OrderLineLeft;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface DeliveryChallanMapper {

    DeliveryChallanSummaryResponse toSummary(DeliveryChallan challan);

    DeliveryChallanDetailResponse toDetail(DeliveryChallan challan, List<String> checkers);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "quantity")
    @Mapping(target = "freeQty", source = "freeQty", qualifiedByName = "quantity")
    DeliveryChallanLineResponse toLine(DeliveryChallanLine line);

    @Mapping(target = "ordered", source = "qty", qualifiedByName = "quantity")
    @Mapping(target = "orderedFree", source = "freeQty", qualifiedByName = "quantity")
    @Mapping(target = "packed", source = "packedQty", qualifiedByName = "quantity")
    @Mapping(target = "packedFree", source = "packedFreeQty", qualifiedByName = "quantity")
    @Mapping(target = "left", expression = "java(SalesText.quantity(line.getQty().subtract(line.getPackedQty())))")
    @Mapping(target = "leftFree", expression = "java(SalesText.quantity(line.getFreeQty().subtract(line.getPackedFreeQty())))")
    DeliveryChallanPendingLineResponse toPending(OrderLineLeft line);
}
