package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.PeriodFigures;
import com.setupsworks.marunthagam.modules.sales.domain.SubStockist;
import com.setupsworks.marunthagam.modules.sales.domain.SubStockistSale;
import com.setupsworks.marunthagam.modules.sales.domain.SubStockistSaleLine;
import com.setupsworks.marunthagam.modules.sales.domain.SubStockistSettlement;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistClaimResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistHoldingResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSaleLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSaleResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSettlementPreviewResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSettlementResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSupplyResponse;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistRepository;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface SubStockistMapper {

    @Mapping(target = "customerId", source = "partyId")
    @Mapping(target = "commissionPercent", source = "commissionPercent", qualifiedByName = "amount")
    SubStockistResponse toResponse(SubStockist subStockist);

    @Mapping(target = "supplied", source = "supplied", qualifiedByName = "plain")
    @Mapping(target = "returned", source = "returned", qualifiedByName = "plain")
    @Mapping(target = "sold", source = "sold", qualifiedByName = "plain")
    @Mapping(target = "held", source = "held", qualifiedByName = "plain")
    SubStockistHoldingResponse toHolding(SubStockistRepository.Holding holding);

    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "amount")
    @Mapping(target = "total", source = "total", qualifiedByName = "amount")
    SubStockistSupplyResponse toSupply(SubStockistRepository.Supply supply);

    @Mapping(target = "claimed", source = "claimed", qualifiedByName = "amount")
    @Mapping(target = "credited", source = "credited", qualifiedByName = "amount")
    SubStockistClaimResponse toClaim(SubStockistRepository.Claim claim);

    @Mapping(target = "total", source = "total", qualifiedByName = "amount")
    SubStockistSaleResponse toSale(SubStockistSale sale);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    @Mapping(target = "freeQty", source = "freeQty", qualifiedByName = "plain")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "amount")
    @Mapping(target = "amount", source = "amount", qualifiedByName = "amount")
    SubStockistSaleLineResponse toLine(SubStockistSaleLine line);

    @Mapping(target = "secondaryValue", source = "secondaryValue", qualifiedByName = "amount")
    @Mapping(target = "commissionPercent", source = "commissionPercent", qualifiedByName = "amount")
    @Mapping(target = "commissionAmount", source = "commissionAmount", qualifiedByName = "amount")
    @Mapping(target = "claimsCredited", source = "claimsCredited", qualifiedByName = "amount")
    SubStockistSettlementPreviewResponse toPreview(PeriodFigures figures);

    @Mapping(target = "secondaryValue", source = "secondaryValue", qualifiedByName = "amount")
    @Mapping(target = "commissionPercent", source = "commissionPercent", qualifiedByName = "amount")
    @Mapping(target = "commissionAmount", source = "commissionAmount", qualifiedByName = "amount")
    @Mapping(target = "claimsCredited", source = "claimsCredited", qualifiedByName = "amount")
    SubStockistSettlementResponse toSettlement(SubStockistSettlement settlement);
}
