package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAdjustmentLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAdjustmentReasonResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAdjustmentResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAdjustmentSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentQueries.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentQueries.Line;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentQueries.Reason;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface StockAdjustmentMapper {

    StockAdjustmentReasonResponse toReason(Reason reason);

    StockAdjustmentSummaryResponse toSummary(Header header, String createdByName);

    @Mapping(target = "mrp", source = "mrp", qualifiedByName = "four")
    @Mapping(target = "qtyChange", source = "qtyChange", qualifiedByName = "four")
    @Mapping(target = "qtyBefore", source = "qtyBefore", qualifiedByName = "four")
    @Mapping(target = "qtyAfter", source = "qtyAfter", qualifiedByName = "four")
    StockAdjustmentLineResponse toLine(Line line);

    StockAdjustmentResponse toDetail(Header header, String createdByName, String decidedByName, List<StockAdjustmentLineResponse> lines);
}
