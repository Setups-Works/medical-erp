package com.setupsworks.marunthagam.modules.purchase.mapper;

import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseLine;
import com.setupsworks.marunthagam.modules.purchase.domain.RateContractRules;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseEntryDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseEntryLineResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.RateDeviationResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

@Mapper(uses = DecimalText.class)
public interface PurchaseEntryMapper {

    @Mapping(target = "branchId", source = "invoice.branch.id")
    @Mapping(target = "branchName", source = "invoice.branch.name")
    @Mapping(target = "supplierId", source = "invoice.supplier.id")
    @Mapping(target = "supplierName", source = "invoice.supplier.name")
    @Mapping(target = "taxable", source = "invoice.taxableTotal", qualifiedByName = "two")
    @Mapping(target = "cgst", source = "invoice.cgstTotal", qualifiedByName = "two")
    @Mapping(target = "sgst", source = "invoice.sgstTotal", qualifiedByName = "two")
    @Mapping(target = "igst", source = "invoice.igstTotal", qualifiedByName = "two")
    @Mapping(target = "discount", source = "invoice.discountTotal", qualifiedByName = "two")
    @Mapping(target = "freight", source = "invoice.freight", qualifiedByName = "two")
    @Mapping(target = "otherCharges", source = "invoice.otherCharges", qualifiedByName = "two")
    @Mapping(target = "roundOff", source = "invoice.roundOff", qualifiedByName = "two")
    @Mapping(target = "grandTotal", source = "invoice.grandTotal", qualifiedByName = "two")
    PurchaseEntryDetailResponse toDetail(PurchaseInvoice invoice, List<PurchaseLine> lines,
            List<RateContractRules.Deviation> deviations, List<String> possibleDuplicates, String supplierGstWarning);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemCode", source = "item.code")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "expiry", source = "expiry", qualifiedByName = "monthYear")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    @Mapping(target = "freeQty", source = "freeQty", qualifiedByName = "plain")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "plain")
    @Mapping(target = "mrp", source = "mrp", qualifiedByName = "plain")
    @Mapping(target = "ptr", source = "ptr", qualifiedByName = "plain")
    @Mapping(target = "pts", source = "pts", qualifiedByName = "plain")
    @Mapping(target = "sellingRate", source = "sellingRate", qualifiedByName = "plain")
    @Mapping(target = "schemePct", source = "schemePct", qualifiedByName = "plain")
    @Mapping(target = "discountPct", source = "discountPct", qualifiedByName = "plain")
    @Mapping(target = "cashDiscountPct", source = "cashDiscountPct", qualifiedByName = "plain")
    @Mapping(target = "specialDiscountPct", source = "specialDiscountPct", qualifiedByName = "plain")
    @Mapping(target = "gstRate", source = "gstRate", qualifiedByName = "plain")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "two")
    @Mapping(target = "cgst", source = "cgst", qualifiedByName = "two")
    @Mapping(target = "sgst", source = "sgst", qualifiedByName = "two")
    @Mapping(target = "igst", source = "igst", qualifiedByName = "two")
    @Mapping(target = "total", source = "total", qualifiedByName = "two")
    PurchaseEntryLineResponse toLine(PurchaseLine line);

    RateDeviationResponse toDeviation(RateContractRules.Deviation deviation);

    /** As printed on the pack: 03/2028. */
    @Named("monthYear")
    default String monthYear(LocalDate expiry) {
        return expiry == null ? null : String.format("%02d/%d", expiry.getMonthValue(), expiry.getYear());
    }
}
