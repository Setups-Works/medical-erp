package com.setupsworks.marunthagam.modules.compliance.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.compliance.domain.CeilingPrice;
import com.setupsworks.marunthagam.modules.compliance.domain.CeilingRules;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingBatchResultResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingEntryResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingSummaryResponse;
import com.setupsworks.marunthagam.modules.compliance.repository.CeilingPriceRepository;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: the status and the check result come from the service. */
@Mapper
public interface CeilingPriceMapper {

    @Mapping(target = "itemId", source = "price.item.id")
    @Mapping(target = "itemName", source = "price.item.name")
    @Mapping(target = "ceilingPrice", source = "price.price")
    CeilingEntryResponse toResponse(CeilingPrice price, String status);

    @Mapping(target = "activeCount", source = "active")
    @Mapping(target = "upcomingCount", source = "upcoming")
    @Mapping(target = "endedCount", source = "ended")
    CeilingSummaryResponse toSummary(CeilingPriceRepository.Counts counts);

    CeilingBatchResultResponse toResult(CeilingPriceRepository.BatchFact batch, CeilingRules.Check check);

    /** Money and quantities are plain decimal text, never with an exponent. */
    default String plain(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }
}
