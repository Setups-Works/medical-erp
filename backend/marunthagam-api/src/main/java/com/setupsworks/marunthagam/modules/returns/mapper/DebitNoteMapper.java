package com.setupsworks.marunthagam.modules.returns.mapper;

import com.setupsworks.marunthagam.modules.returns.domain.PurchaseDebitNote;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturn;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnParty;
import com.setupsworks.marunthagam.modules.returns.dto.response.DebitNoteDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.DebitNoteReturnResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.DebitNoteSummaryResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.DebitNoteSupplierResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface DebitNoteMapper {

    @Mapping(target = "branchName", source = "place.name")
    @Mapping(target = "supplierId", source = "party.id")
    @Mapping(target = "supplierName", source = "party.name")
    @Mapping(target = "returnDocNo", source = "purchaseReturn.docNo")
    @Mapping(target = "grandTotal", source = "totals.grand", qualifiedByName = "money")
    DebitNoteSummaryResponse toSummary(PurchaseDebitNote note);

    @Mapping(target = "branchId", source = "note.place.id")
    @Mapping(target = "branchName", source = "note.place.name")
    @Mapping(target = "supplier", source = "note.party")
    @Mapping(target = "purchaseReturn", expression = "java(toReturn(note.getPurchaseReturn(), reasonLabel))")
    @Mapping(target = "taxableTotal", source = "note.totals.taxable", qualifiedByName = "money")
    @Mapping(target = "cgstTotal", source = "note.totals.cgst", qualifiedByName = "money")
    @Mapping(target = "sgstTotal", source = "note.totals.sgst", qualifiedByName = "money")
    @Mapping(target = "igstTotal", source = "note.totals.igst", qualifiedByName = "money")
    @Mapping(target = "cessTotal", source = "note.totals.cess", qualifiedByName = "money")
    @Mapping(target = "roundOff", source = "note.totals.roundOff", qualifiedByName = "money")
    @Mapping(target = "grandTotal", source = "note.totals.grand", qualifiedByName = "money")
    DebitNoteDetailResponse toDetail(PurchaseDebitNote note, String reasonLabel);

    DebitNoteSupplierResponse toSupplier(ReturnParty party);

    DebitNoteReturnResponse toReturn(PurchaseReturn goods, String reasonLabel);
}
