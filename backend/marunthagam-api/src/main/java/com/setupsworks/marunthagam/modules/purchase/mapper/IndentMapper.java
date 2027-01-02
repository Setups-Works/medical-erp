package com.setupsworks.marunthagam.modules.purchase.mapper;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts;
import com.setupsworks.marunthagam.modules.inventory.api.StockTransfers;
import com.setupsworks.marunthagam.modules.purchase.domain.Indent;
import com.setupsworks.marunthagam.modules.purchase.domain.IndentLine;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrder;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentBranchOptionResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentConsolidatedItemResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentDocRefResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentLineResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentOutletQtyResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentOutletStatusResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentSuggestionResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentSummaryResponse;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentLineRepository.OpenLine;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentRepository.OutletCount;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface IndentMapper {

    IndentBranchOptionResponse toBranch(BranchSummary branch);

    @Mapping(target = "branchId", source = "indent.branch.id")
    @Mapping(target = "branchName", source = "indent.branch.name")
    IndentSummaryResponse toSummary(Indent indent, long lines, long handledLines);

    @Mapping(target = "branchId", source = "indent.branch.id")
    @Mapping(target = "branchName", source = "indent.branch.name")
    IndentDetailResponse toDetail(Indent indent, List<IndentLineResponse> lines);

    @Mapping(target = "id", source = "line.id")
    @Mapping(target = "itemId", source = "line.item.id")
    @Mapping(target = "itemName", source = "line.item.name")
    @Mapping(target = "itemCode", source = "line.item.code")
    @Mapping(target = "qty", source = "line.qty", qualifiedByName = "plain")
    @Mapping(target = "qtyFulfilled", source = "line.qtyFulfilled", qualifiedByName = "plain")
    @Mapping(target = "purchaseOrder", source = "purchaseOrder")
    @Mapping(target = "stockTransfer", source = "stockTransfer")
    IndentLineResponse toLine(IndentLine line, IndentDocRefResponse purchaseOrder, IndentDocRefResponse stockTransfer);

    IndentDocRefResponse toDocRef(PurchaseOrder order);

    IndentDocRefResponse toDocRef(StockTransfers.Brief transfer);

    @Mapping(target = "itemId", source = "itemId")
    @Mapping(target = "itemName", source = "itemName")
    @Mapping(target = "onHand", source = "stock.onHand", qualifiedByName = "plain")
    @Mapping(target = "minQty", source = "stock.minQty", qualifiedByName = "plain")
    @Mapping(target = "maxQty", source = "stock.maxQty", qualifiedByName = "plain")
    @Mapping(target = "alreadyAsked", source = "alreadyAsked", qualifiedByName = "plain")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    IndentSuggestionResponse toSuggestion(UUID itemId, String itemName, ReorderFacts.ItemStock stock,
            BigDecimal alreadyAsked, BigDecimal qty);

    @Mapping(target = "itemId", source = "first.itemId")
    @Mapping(target = "itemName", source = "first.itemName")
    @Mapping(target = "itemCode", source = "first.itemCode")
    @Mapping(target = "totalQty", source = "total", qualifiedByName = "plain")
    @Mapping(target = "onHand", source = "onHand", qualifiedByName = "plain")
    @Mapping(target = "outlets", source = "lines")
    IndentConsolidatedItemResponse toConsolidatedItem(OpenLine first, BigDecimal total, BigDecimal onHand,
            List<OpenLine> lines);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    IndentOutletQtyResponse toOutletQty(OpenLine line);

    /** The counts of one outlet, one per status; never empty. */
    default IndentOutletStatusResponse toOutletStatus(List<OutletCount> counts) {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        counts.forEach(c -> byStatus.put(c.getStatus().name(), c.getIndents()));
        return new IndentOutletStatusResponse(counts.getFirst().getBranchId(), counts.getFirst().getBranchName(),
                byStatus, counts.stream().mapToLong(OutletCount::getIndents).sum());
    }
}
