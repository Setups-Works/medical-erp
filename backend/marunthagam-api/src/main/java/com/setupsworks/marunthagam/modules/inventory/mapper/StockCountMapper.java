package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountBranchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.StockCountQueries.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockCountQueries.Line;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface StockCountMapper {

    StockCountSummaryResponse toSummary(Header header);

    StockCountBranchResponse toBranch(BranchSummary branch);

    @Mapping(target = "systemQty", source = "line.systemQty", qualifiedByName = "plain")
    @Mapping(target = "countedQty", source = "line.countedQty", qualifiedByName = "plain")
    @Mapping(target = "varianceQty", source = "variance", qualifiedByName = "plain")
    @Mapping(target = "varianceValue", source = "value", qualifiedByName = "two")
    StockCountLineResponse toLine(Line line, BigDecimal variance, BigDecimal value);

    @Mapping(target = "lines", source = "batches")
    @Mapping(target = "totalVarianceValue", source = "total", qualifiedByName = "two")
    StockCountDetailResponse toDetail(Header header, BigDecimal total, List<StockCountLineResponse> batches);
}
