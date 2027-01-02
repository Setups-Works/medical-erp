package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.inventory.dto.response.StockVoucherBranchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockVoucherDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockVoucherLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockVoucherSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.StockVoucherQueries.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockVoucherQueries.Line;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface StockVoucherMapper {

    @Mapping(target = "lines", source = "header.lineCount")
    StockVoucherSummaryResponse toSummary(Header header, String reasonLabel);

    StockVoucherBranchResponse toBranch(BranchSummary branch);

    @Mapping(target = "mrp", source = "mrp", qualifiedByName = "four")
    @Mapping(target = "unitCost", source = "unitCost", qualifiedByName = "four")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "four")
    StockVoucherLineResponse toLine(Line line);

    StockVoucherDetailResponse toDetail(Header header, String reasonLabel, List<StockVoucherLineResponse> lines);
}
