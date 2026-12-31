package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.Quotation;
import com.setupsworks.marunthagam.modules.sales.domain.QuotationLine;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationSummaryResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface QuotationMapper {

    /** {@code status}: as shown, so EXPIRED for an open quotation past its date. */
    @Mapping(target = "status", source = "status")
    @Mapping(target = "grandTotal", source = "q.grandTotal", qualifiedByName = "amount")
    QuotationSummaryResponse toSummary(Quotation q, String status);

    @Mapping(target = "status", source = "status")
    @Mapping(target = "billDiscountPct", source = "q.billDiscountPct", qualifiedByName = "plain")
    @Mapping(target = "subtotal", source = "q.subtotal", qualifiedByName = "amount")
    @Mapping(target = "discount", source = "q.discount", qualifiedByName = "amount")
    @Mapping(target = "taxable", source = "q.taxable", qualifiedByName = "amount")
    @Mapping(target = "tax", source = "q.tax", qualifiedByName = "amount")
    @Mapping(target = "roundOff", source = "q.roundOff", qualifiedByName = "amount")
    @Mapping(target = "grandTotal", source = "q.grandTotal", qualifiedByName = "amount")
    QuotationDetailResponse toDetail(Quotation q, String status);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    @Mapping(target = "looseQty", source = "looseQty", qualifiedByName = "plain")
    @Mapping(target = "discountPct", source = "discountPct", qualifiedByName = "plain")
    @Mapping(target = "gstRate", source = "gstRate", qualifiedByName = "plain")
    @Mapping(target = "mrp", source = "mrp", qualifiedByName = "amount")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "amount")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "amount")
    @Mapping(target = "tax", source = "tax", qualifiedByName = "amount")
    @Mapping(target = "total", source = "total", qualifiedByName = "amount")
    QuotationLineResponse toLine(QuotationLine line);
}
