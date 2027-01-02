package com.setupsworks.marunthagam.modules.purchase.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceipt;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptLine;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseSupplier;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptLineResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptOrderResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptSummaryResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptSupplierResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseBranchOptionResponse;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptLineRepository.Totals;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptOrderShareRepository.OrderRef;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface GoodsReceiptMapper {

    @Mapping(target = "branchId", source = "note.branch.id")
    @Mapping(target = "branchName", source = "note.branch.name")
    @Mapping(target = "supplierId", source = "note.supplier.id")
    @Mapping(target = "supplierName", source = "note.supplier.name")
    @Mapping(target = "receivedQty", source = "totals.received", qualifiedByName = "three")
    @Mapping(target = "damagedQty", source = "totals.damaged", qualifiedByName = "three")
    GoodsReceiptSummaryResponse toSummary(GoodsReceipt note, Totals totals);

    @Mapping(target = "branchId", source = "note.branch.id")
    @Mapping(target = "branchName", source = "note.branch.name")
    @Mapping(target = "receivedQty", source = "received", qualifiedByName = "three")
    @Mapping(target = "damagedQty", source = "damaged", qualifiedByName = "three")
    GoodsReceiptDetailResponse toDetail(GoodsReceipt note, BigDecimal received, BigDecimal damaged,
            List<GoodsReceiptLineResponse> lines, List<GoodsReceiptOrderResponse> orders);

    @Mapping(target = "itemId", source = "line.item.id")
    @Mapping(target = "itemCode", source = "line.item.code")
    @Mapping(target = "itemName", source = "line.item.name")
    @Mapping(target = "mrp", source = "line.mrp", qualifiedByName = "four")
    @Mapping(target = "receivedQty", source = "line.receivedQty", qualifiedByName = "three")
    @Mapping(target = "freeQty", source = "line.freeQty", qualifiedByName = "three")
    @Mapping(target = "shortQty", source = "line.shortQty", qualifiedByName = "three")
    @Mapping(target = "excessQty", source = "line.excessQty", qualifiedByName = "three")
    @Mapping(target = "damagedQty", source = "line.damagedQty", qualifiedByName = "three")
    GoodsReceiptLineResponse toLine(GoodsReceiptLine line, boolean expired);

    GoodsReceiptSupplierResponse toSupplier(PurchaseSupplier supplier);

    GoodsReceiptOrderResponse toOrder(OrderRef order);

    PurchaseBranchOptionResponse toBranch(BranchSummary branch);
}
