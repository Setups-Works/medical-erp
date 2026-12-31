package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.SalesTarget;
import com.setupsworks.marunthagam.modules.sales.domain.SalesTargetRules;
import com.setupsworks.marunthagam.modules.sales.domain.TargetProgress;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetSlabResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface SalesTargetMapper {

    @Mapping(target = "target", source = "terms.target", qualifiedByName = "amount")
    @Mapping(target = "from", source = "terms.from")
    @Mapping(target = "to", source = "terms.to")
    @Mapping(target = "incentiveType", source = "terms.incentiveType")
    @Mapping(target = "slabs", source = "terms.slabs")
    @Mapping(target = "notes", source = "terms.notes")
    @Mapping(target = "achieved", source = "progress.achieved", qualifiedByName = "amount")
    @Mapping(target = "percent", source = "progress.percent", qualifiedByName = "exact")
    @Mapping(target = "netSales", source = "progress.netSales", qualifiedByName = "amount")
    @Mapping(target = "incentive", source = "progress.incentive", qualifiedByName = "exact")
    SalesTargetResponse toResponse(SalesTarget t, SalesTarget.Terms terms, TargetProgress progress);

    @Mapping(target = "fromPercent", source = "fromPercent", qualifiedByName = "amount")
    @Mapping(target = "reward", source = "reward", qualifiedByName = "amount")
    SalesTargetSlabResponse toSlab(SalesTargetRules.Slab slab);
}
