package com.setupsworks.marunthagam.modules.returns.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.returns.domain.Replacement;
import com.setupsworks.marunthagam.modules.returns.domain.ReplacementLine;
import com.setupsworks.marunthagam.modules.returns.domain.ReplacementSupply;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementBranchResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementInvoiceItemResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementReturnLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementRowResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementSummaryResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementSupplyResponse;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementRepository.Capacity;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementRepository.Counts;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementRepository.LineTotals;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementRepository.ReturnOfLine;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementRepository.Returnable;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface ReplacementMapper {

    @Mapping(target = "id", source = "r.id")
    @Mapping(target = "customerName", source = "r.customer.name")
    @Mapping(target = "lines", source = "totals.lineCount")
    @Mapping(target = "qtyDue", source = "totals.qtyDue", qualifiedByName = "plain")
    @Mapping(target = "qtyReplaced", source = "totals.qtyReplaced", qualifiedByName = "plain")
    ReplacementRowResponse toRow(Replacement r, LineTotals totals, long ageDays);

    @Mapping(target = "pendingQty", source = "pending", qualifiedByName = "plain")
    ReplacementSummaryResponse toSummary(Counts counts);

    @Mapping(target = "branchId", source = "r.place.id")
    @Mapping(target = "branchName", source = "r.place.name")
    @Mapping(target = "customerId", source = "r.customer.id")
    @Mapping(target = "customerName", source = "r.customer.name")
    @Mapping(target = "qtyDue", source = "r.qtyDue", qualifiedByName = "plain")
    @Mapping(target = "qtyReplaced", source = "r.qtyReplaced", qualifiedByName = "plain")
    @Mapping(target = "lines", source = "lines")
    ReplacementDetailResponse toDetail(Replacement r, long ageDays, List<ReplacementLineResponse> lines,
            List<ReplacementSupplyResponse> supplies);

    @Mapping(target = "qtyDue", source = "line.qtyDue", qualifiedByName = "plain")
    @Mapping(target = "qtyReplaced", source = "line.qtyReplaced", qualifiedByName = "plain")
    @Mapping(target = "remaining", source = "line.remaining", qualifiedByName = "plain")
    @Mapping(target = "returnId", source = "origin.returnId")
    @Mapping(target = "returnNo", source = "origin.returnNo")
    ReplacementLineResponse toLine(ReplacementLine line, ReturnOfLine origin);

    @Mapping(target = "lineId", source = "line.id")
    @Mapping(target = "itemName", source = "line.itemName")
    @Mapping(target = "invoiceId", source = "bill.id")
    @Mapping(target = "invoiceNo", source = "bill.docNo")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    ReplacementSupplyResponse toSupply(ReplacementSupply supply);

    @Mapping(target = "returned", source = "qty", qualifiedByName = "plain")
    @Mapping(target = "promised", source = "promised", qualifiedByName = "plain")
    @Mapping(target = "available", expression = "java(AmountText.plain(line.getQty().subtract(line.getPromised())))")
    ReplacementReturnLineResponse toReturnLine(Returnable line);

    @Mapping(target = "free", expression = "java(AmountText.plain(item.getFlagged().subtract(item.getUsed())))")
    ReplacementInvoiceItemResponse toInvoiceItem(Capacity item);

    ReplacementBranchResponse toBranch(BranchSummary branch);
}
