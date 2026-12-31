package com.setupsworks.marunthagam.modules.returns.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.returns.domain.PurchaseDebitNote;
import com.setupsworks.marunthagam.modules.returns.domain.RateNoteBill;
import com.setupsworks.marunthagam.modules.returns.domain.RateNoteLine;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNote;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteBucketResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteInvoiceResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteSettleResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteSummaryResponse;
import com.setupsworks.marunthagam.modules.returns.repository.RateNoteLineRepository.NoteRow;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface RateNoteMapper {

    @Mapping(target = "kind", expression = "java(\"SALE\".equals(row.getSide()) ? \"CREDIT\" : \"DEBIT\")")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "rupees")
    @Mapping(target = "tax", source = "tax", qualifiedByName = "rupees")
    @Mapping(target = "grandTotal", source = "grandTotal", qualifiedByName = "rupees")
    RateNoteSummaryResponse toSummary(NoteRow row);

    @Mapping(target = "side", constant = "SALE")
    @Mapping(target = "kind", constant = "CREDIT")
    @Mapping(target = "partyId", source = "party.id")
    @Mapping(target = "invoiceId", source = "bill.id")
    @Mapping(target = "invoiceNo", source = "bill.docNo")
    @Mapping(target = "taxable", source = "totals.taxable", qualifiedByName = "rupees")
    @Mapping(target = "tax", source = "totals.gst", qualifiedByName = "rupees")
    @Mapping(target = "grandTotal", source = "totals.grand", qualifiedByName = "rupees")
    RateNoteSummaryResponse toSummary(SalesCreditNote note);

    @Mapping(target = "side", constant = "PURCHASE")
    @Mapping(target = "kind", constant = "DEBIT")
    @Mapping(target = "partyId", source = "party.id")
    @Mapping(target = "partyName", source = "party.name")
    @Mapping(target = "invoiceId", source = "bill.id")
    @Mapping(target = "invoiceNo", source = "bill.docNo")
    @Mapping(target = "taxable", source = "totals.taxable", qualifiedByName = "rupees")
    @Mapping(target = "tax", source = "totals.gst", qualifiedByName = "rupees")
    @Mapping(target = "grandTotal", source = "totals.grand", qualifiedByName = "rupees")
    @Mapping(target = "settleMode", ignore = true)
    RateNoteSummaryResponse toSummary(PurchaseDebitNote note);

    @Mapping(target = "gstRate", source = "gstRate", qualifiedByName = "plain")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "rupees")
    @Mapping(target = "cgst", source = "cgst", qualifiedByName = "rupees")
    @Mapping(target = "sgst", source = "sgst", qualifiedByName = "rupees")
    @Mapping(target = "igst", source = "igst", qualifiedByName = "rupees")
    RateNoteLineResponse toLine(RateNoteLine line);

    @Mapping(target = "grandTotal", source = "bill.grandTotal", qualifiedByName = "rupees")
    RateNoteInvoiceResponse toInvoice(RateNoteBill bill, String side, String split, List<RateNoteBucketResponse> buckets);

    @Mapping(target = "gstRate", source = "gstRate", qualifiedByName = "plain")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "rupees")
    @Mapping(target = "noted", source = "noted", qualifiedByName = "rupees")
    @Mapping(target = "room", source = "room", qualifiedByName = "rupees")
    RateNoteBucketResponse toBucket(BigDecimal gstRate, BigDecimal taxable, BigDecimal noted, BigDecimal room);

    RateNoteSettleResponse toSettle(LookupItem mode);
}
