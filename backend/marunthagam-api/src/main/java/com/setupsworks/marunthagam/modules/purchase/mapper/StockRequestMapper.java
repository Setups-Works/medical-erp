package com.setupsworks.marunthagam.modules.purchase.mapper;

import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestBranchResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestResponse;
import com.setupsworks.marunthagam.modules.purchase.repository.StockRequestRepository.RequestRow;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface StockRequestMapper {

    StockRequestBranchResponse toBranch(BranchSummary branch);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    StockRequestResponse toResponse(RequestRow row);
}
