package com.setupsworks.marunthagam.modules.sales.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.HeldBill;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBillLine;
import com.setupsworks.marunthagam.modules.sales.dto.response.HeldBillActionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.HeldBillDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.HeldBillLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.HeldBillSummaryResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface HeldBillMapper {

    @Mapping(target = "heldById", source = "bill.heldBy")
    @Mapping(target = "qtyTotal", source = "bill.qtyTotal", qualifiedByName = "plain")
    HeldBillSummaryResponse toSummary(HeldBill bill, String heldByName);

    @Mapping(target = "heldById", source = "bill.heldBy")
    @Mapping(target = "discardedById", source = "bill.discardedBy")
    @Mapping(target = "lineCount", expression = "java(bill.getLines().size())")
    @Mapping(target = "qtyTotal", expression = "java(SalesText.plain(bill.totalQty()))")
    HeldBillDetailResponse toDetail(HeldBill bill, String heldByName, String discardedByName, List<HeldBillActionResponse> actions);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    @Mapping(target = "freeQty", source = "freeQty", qualifiedByName = "plain")
    @Mapping(target = "mrp", source = "mrp", qualifiedByName = "plain")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "plain")
    @Mapping(target = "discountPct", source = "discountPct", qualifiedByName = "plain")
    HeldBillLineResponse toLine(HeldBillLine line);
}
