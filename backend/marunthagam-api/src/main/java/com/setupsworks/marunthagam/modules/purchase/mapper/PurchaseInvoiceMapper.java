package com.setupsworks.marunthagam.modules.purchase.mapper;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseInvoiceSummaryResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface PurchaseInvoiceMapper {

    @Mapping(target = "branchId", source = "branch.id")
    @Mapping(target = "branchName", source = "branch.name")
    @Mapping(target = "supplierId", source = "supplier.id")
    @Mapping(target = "supplierName", source = "supplier.name")
    @Mapping(target = "taxableTotal", source = "taxableTotal", qualifiedByName = "four")
    @Mapping(target = "taxTotal", source = "taxTotal", qualifiedByName = "four")
    @Mapping(target = "discountTotal", source = "discountTotal", qualifiedByName = "four")
    @Mapping(target = "grandTotal", source = "grandTotal", qualifiedByName = "four")
    PurchaseInvoiceSummaryResponse toSummary(PurchaseInvoice invoice);
}
