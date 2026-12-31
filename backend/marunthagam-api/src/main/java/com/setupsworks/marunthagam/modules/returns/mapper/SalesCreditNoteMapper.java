package com.setupsworks.marunthagam.modules.returns.mapper;

import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNote;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;
import com.setupsworks.marunthagam.modules.returns.domain.SoldBill;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteInvoiceResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteReturnResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteSettleResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteSummaryResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface SalesCreditNoteMapper {

    @Mapping(target = "creditNoteNo", source = "note.docNo")
    @Mapping(target = "noteDate", source = "note.docDate")
    @Mapping(target = "branchId", source = "note.place.id")
    @Mapping(target = "branchName", source = "note.place.name")
    @Mapping(target = "customerName", source = "note.partyName")
    @Mapping(target = "partyId", source = "note.party.id")
    @Mapping(target = "salesReturnId", source = "note.salesReturn.id")
    @Mapping(target = "salesReturnNo", source = "note.salesReturn.returnNo")
    @Mapping(target = "salesInvoiceId", source = "note.bill.id")
    @Mapping(target = "salesInvoiceNo", source = "note.bill.docNo")
    @Mapping(target = "net", source = "note.totals.grand", qualifiedByName = "money")
    SalesCreditNoteSummaryResponse toSummary(SalesCreditNote note, String settleLabel);

    @Mapping(target = "creditNoteNo", source = "note.docNo")
    @Mapping(target = "noteDate", source = "note.docDate")
    @Mapping(target = "branchId", source = "note.place.id")
    @Mapping(target = "branchName", source = "note.place.name")
    @Mapping(target = "customerName", source = "note.partyName")
    @Mapping(target = "partyId", source = "note.party.id")
    @Mapping(target = "invoice", source = "note.bill")
    @Mapping(target = "taxableTotal", source = "note.totals.taxable", qualifiedByName = "money")
    @Mapping(target = "cgstTotal", source = "note.totals.cgst", qualifiedByName = "money")
    @Mapping(target = "sgstTotal", source = "note.totals.sgst", qualifiedByName = "money")
    @Mapping(target = "igstTotal", source = "note.totals.igst", qualifiedByName = "money")
    @Mapping(target = "cessTotal", source = "note.totals.cess", qualifiedByName = "money")
    @Mapping(target = "roundOff", source = "note.totals.roundOff", qualifiedByName = "money")
    @Mapping(target = "net", source = "note.totals.grand", qualifiedByName = "money")
    SalesCreditNoteDetailResponse toDetail(SalesCreditNote note, String settleLabel);

    SalesCreditNoteReturnResponse toReturn(SalesReturn goods);

    SalesCreditNoteInvoiceResponse toInvoice(SoldBill bill);

    SalesCreditNoteSettleResponse toSettle(LookupItem mode);
}
