package com.setupsworks.marunthagam.modules.purchase.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrder;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseSupplier;
import com.setupsworks.marunthagam.modules.purchase.dto.response.OrderDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.OrderEmailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.OrderLineResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.OrderSummaryResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.OrderSupplierResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseBranchOptionResponse;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderEmailRepository.SentEmail;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderLineRepository.LineRow;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface PurchaseOrderMapper {

    @Mapping(target = "branchId", source = "order.branch.id")
    @Mapping(target = "branchName", source = "order.branch.name")
    @Mapping(target = "supplierId", source = "order.supplier.id")
    @Mapping(target = "supplierName", source = "order.supplier.name")
    @Mapping(target = "subtotal", source = "order.subtotal", qualifiedByName = "four")
    OrderSummaryResponse toSummary(PurchaseOrder order, int lineCount);

    @Mapping(target = "branchId", source = "order.branch.id")
    @Mapping(target = "branchName", source = "order.branch.name")
    @Mapping(target = "subtotal", source = "order.subtotal", qualifiedByName = "four")
    OrderDetailResponse toDetail(PurchaseOrder order, List<OrderLineResponse> lines);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "three")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "four")
    @Mapping(target = "amount", source = "amount", qualifiedByName = "four")
    @Mapping(target = "receivedQty", source = "receivedQty", qualifiedByName = "three")
    OrderLineResponse toLine(LineRow line);

    OrderSupplierResponse toSupplier(PurchaseSupplier supplier);

    PurchaseBranchOptionResponse toBranch(BranchSummary branch);

    OrderEmailResponse toEmail(SentEmail email);
}
