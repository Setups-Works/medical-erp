package com.setupsworks.marunthagam.modules.returns.mapper;

import com.setupsworks.marunthagam.modules.returns.domain.BoughtBill;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturn;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnLine;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnParty;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnBranchResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnInvoiceResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnReasonResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnSummaryResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnSupplierResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface PurchaseReturnMapper {

    @Mapping(target = "branchId", source = "goods.place.id")
    @Mapping(target = "branchName", source = "goods.place.name")
    @Mapping(target = "supplierId", source = "goods.party.id")
    @Mapping(target = "supplierName", source = "goods.party.name")
    @Mapping(target = "invoiceDocNo", source = "goods.bill.docNo")
    @Mapping(target = "grandTotal", source = "goods.totals.grand", qualifiedByName = "money")
    PurchaseReturnSummaryResponse toSummary(PurchaseReturn goods, String reasonLabel, int lineCount);

    @Mapping(target = "branchId", source = "goods.place.id")
    @Mapping(target = "branchName", source = "goods.place.name")
    @Mapping(target = "supplier", source = "goods.party")
    @Mapping(target = "invoice", source = "goods.bill")
    @Mapping(target = "taxableTotal", source = "goods.totals.taxable", qualifiedByName = "money")
    @Mapping(target = "cgstTotal", source = "goods.totals.cgst", qualifiedByName = "money")
    @Mapping(target = "sgstTotal", source = "goods.totals.sgst", qualifiedByName = "money")
    @Mapping(target = "igstTotal", source = "goods.totals.igst", qualifiedByName = "money")
    @Mapping(target = "cessTotal", source = "goods.totals.cess", qualifiedByName = "money")
    @Mapping(target = "roundOff", source = "goods.totals.roundOff", qualifiedByName = "money")
    @Mapping(target = "grandTotal", source = "goods.totals.grand", qualifiedByName = "money")
    PurchaseReturnDetailResponse toDetail(PurchaseReturn goods, String reasonLabel);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemCode", source = "item.code")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "batchId", source = "batch.id")
    @Mapping(target = "batchNo", source = "batch.batchNo")
    @Mapping(target = "expiryDate", source = "batch.expiryDate")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "qty")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "money")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "money")
    @Mapping(target = "gstRate", source = "gstRate", qualifiedByName = "money")
    @Mapping(target = "cgst", source = "cgst", qualifiedByName = "money")
    @Mapping(target = "sgst", source = "sgst", qualifiedByName = "money")
    @Mapping(target = "igst", source = "igst", qualifiedByName = "money")
    @Mapping(target = "lineTotal", source = "lineTotal", qualifiedByName = "money")
    PurchaseReturnLineResponse toLine(PurchaseReturnLine line);

    PurchaseReturnSupplierResponse toSupplier(ReturnParty party);

    PurchaseReturnInvoiceResponse toInvoice(BoughtBill bill);

    PurchaseReturnReasonResponse toReason(LookupItem reason);

    PurchaseReturnBranchResponse toBranch(BranchSummary branch);
}
