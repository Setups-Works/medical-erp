package com.setupsworks.marunthagam.modules.accounting.mapper;

import com.setupsworks.marunthagam.modules.accounting.domain.CommissionVoucher;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CommissionListResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CommissionVoucherResponse;
import com.setupsworks.marunthagam.modules.sales.api.CommissionFigures;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface CommissionMapper {

    @Mapping(target = "baseAmount", qualifiedByName = "twoDecimals")
    @Mapping(target = "percent", qualifiedByName = "twoDecimals")
    @Mapping(target = "commission", qualifiedByName = "twoDecimals")
    @Mapping(target = "tdsPercent", qualifiedByName = "twoDecimals")
    @Mapping(target = "tdsAmount", qualifiedByName = "twoDecimals")
    @Mapping(target = "payable", qualifiedByName = "twoDecimals")
    CommissionVoucherResponse toResponse(CommissionVoucher voucher);

    @Mapping(target = "id", source = "line.payeeId")
    @Mapping(target = "percent", source = "line.masterPercent", qualifiedByName = "plain")
    CommissionListResponse.Payee toPayee(CommissionFigures.Line line, CommissionFigures.Payee payeeType);
}
