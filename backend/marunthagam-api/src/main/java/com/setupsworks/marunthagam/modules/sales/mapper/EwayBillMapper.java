package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.EwayBill;
import com.setupsworks.marunthagam.modules.sales.dto.response.EwayBillDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EwayRowResponse;
import com.setupsworks.marunthagam.modules.sales.repository.EwayBillRepository.Work;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface EwayBillMapper {

    @Mapping(target = "value", source = "bill.value", qualifiedByName = "amount")
    EwayBillDetailResponse toDetail(EwayBill bill, String buyerGstin);

    /** An invoice without a bill still has to be prepared. */
    @Mapping(target = "value", source = "value", qualifiedByName = "amount")
    @Mapping(target = "status", source = "status", defaultValue = "TO_PREPARE")
    EwayRowResponse toRow(Work work);

    @Mapping(target = "billId", source = "id")
    @Mapping(target = "buyerGstin", ignore = true)
    @Mapping(target = "value", source = "value", qualifiedByName = "amount")
    EwayRowResponse toRow(EwayBill cancelled);
}
