package com.setupsworks.marunthagam.modules.taxation.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.taxation.domain.RateChange;
import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeLine;
import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeRules;
import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeStatus;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RateChangeLineResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RateChangeResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RateChangeSummaryResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RateChangeTotalsResponse;
import com.setupsworks.marunthagam.modules.taxation.repository.RateChangeRepository.Impact;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/** Copies fields only: the person's name, the lines and the totals are put together by the service. */
@Mapper(uses = Percent.class, imports = RateChangeStatus.class)
public interface RateChangeMapper {

    RateChangeSummaryResponse toSummary(RateChange change, String createdByName);

    @Mapping(target = "lines", source = "report")
    RateChangeResponse toResponse(RateChange change, String createdByName, List<RateChangeLineResponse> report,
            RateChangeTotalsResponse totals);

    @Mapping(target = "status", expression = "java(line.getOldRate() == null ? RateChangeStatus.NEW : RateChangeStatus.CHANGE)")
    @Mapping(target = "stockQty", qualifiedByName = "amount")
    @Mapping(target = "stockValue", qualifiedByName = "amount")
    RateChangeLineResponse toLine(RateChangeLine line);

    @Mapping(target = "medicineCount", source = "medicines")
    @Mapping(target = "batchCount", source = "batches")
    @Mapping(target = "openOrderCount", source = "openOrders")
    @Mapping(target = "stockQty", qualifiedByName = "amount")
    @Mapping(target = "stockValue", qualifiedByName = "amount")
    RateChangeTotalsResponse toTotals(Impact impact);

    /** Decimal text with four places. */
    @Named("amount")
    default String amount(BigDecimal v) {
        return RateChangeRules.amount(v);
    }
}
