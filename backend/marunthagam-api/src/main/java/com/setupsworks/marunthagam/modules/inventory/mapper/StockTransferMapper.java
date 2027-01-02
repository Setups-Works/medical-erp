package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferBranchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferSiteResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.StockTransferQueries.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockTransferQueries.Line;
import com.setupsworks.marunthagam.modules.inventory.repository.StockTransferQueries.Site;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface StockTransferMapper {

    @Mapping(target = "lines", source = "lineCount")
    StockTransferSummaryResponse toSummary(Header header);

    StockTransferBranchResponse toBranch(BranchSummary branch);

    StockTransferSiteResponse toSite(Site site);

    @Mapping(target = "mrp", source = "line.mrp", qualifiedByName = "four")
    @Mapping(target = "qty", source = "line.qty", qualifiedByName = "four")
    @Mapping(target = "value", source = "value", qualifiedByName = "two")
    StockTransferLineResponse toLine(Line line, BigDecimal value);

    @Mapping(target = "totalValue", source = "totalValue", qualifiedByName = "two")
    StockTransferDetailResponse toDetail(Header header, List<StockTransferLineResponse> lines, StockTransferSiteResponse from,
            StockTransferSiteResponse to, BigDecimal totalValue, String supply, boolean taxInvoiceNeeded, String taxInvoiceNo);
}
