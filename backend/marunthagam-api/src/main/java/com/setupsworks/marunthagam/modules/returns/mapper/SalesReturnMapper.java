package com.setupsworks.marunthagam.modules.returns.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.returns.domain.ReturnableLine;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine;
import com.setupsworks.marunthagam.modules.returns.domain.SoldBill;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnableInvoiceLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnableInvoiceResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnExchangeResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnInvoiceResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnReasonResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnSettleResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnSummaryResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface SalesReturnMapper {

    @Mapping(target = "branchId", source = "goods.place.id")
    @Mapping(target = "branchName", source = "goods.place.name")
    @Mapping(target = "customerName", source = "goods.partyName")
    @Mapping(target = "partyId", source = "goods.party.id")
    @Mapping(target = "salesInvoiceId", source = "goods.bill.id")
    @Mapping(target = "salesInvoiceNo", source = "goods.bill.docNo")
    @Mapping(target = "net", source = "goods.totals.grand", qualifiedByName = "money")
    SalesReturnSummaryResponse toSummary(SalesReturn goods, String reasonLabel, int lineCount);

    @Mapping(target = "branchId", source = "goods.place.id")
    @Mapping(target = "branchName", source = "goods.place.name")
    @Mapping(target = "customerName", source = "goods.partyName")
    @Mapping(target = "partyId", source = "goods.party.id")
    @Mapping(target = "invoice", source = "goods.bill")
    @Mapping(target = "lines", source = "lines")
    @Mapping(target = "exchange", source = "exchange")
    @Mapping(target = "taxableTotal", source = "goods.totals.taxable", qualifiedByName = "money")
    @Mapping(target = "cgstTotal", source = "goods.totals.cgst", qualifiedByName = "money")
    @Mapping(target = "sgstTotal", source = "goods.totals.sgst", qualifiedByName = "money")
    @Mapping(target = "igstTotal", source = "goods.totals.igst", qualifiedByName = "money")
    @Mapping(target = "cessTotal", source = "goods.totals.cess", qualifiedByName = "money")
    @Mapping(target = "roundOff", source = "goods.totals.roundOff", qualifiedByName = "money")
    @Mapping(target = "net", source = "goods.totals.grand", qualifiedByName = "money")
    SalesReturnDetailResponse toDetail(SalesReturn goods, String reasonLabel, List<SalesReturnLine> lines,
            SalesReturnExchangeResponse exchange);

    SalesReturnInvoiceResponse toInvoice(SoldBill bill);

    @Mapping(target = "batchId", source = "batch.id")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "money")
    @Mapping(target = "rate", source = "rate", qualifiedByName = "money")
    @Mapping(target = "gstRate", source = "gstRate", qualifiedByName = "money")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "money")
    @Mapping(target = "cgst", source = "cgst", qualifiedByName = "money")
    @Mapping(target = "sgst", source = "sgst", qualifiedByName = "money")
    @Mapping(target = "igst", source = "igst", qualifiedByName = "money")
    @Mapping(target = "lineTotal", source = "lineTotal", qualifiedByName = "money")
    SalesReturnLineResponse toLine(SalesReturnLine line);

    @Mapping(target = "customerName", source = "bill.partyName")
    @Mapping(target = "partyId", source = "bill.party.id")
    @Mapping(target = "grandTotal", source = "bill.grandTotal", qualifiedByName = "money")
    ReturnableInvoiceResponse toReturnable(SoldBill bill, String branchName);

    @Mapping(target = "salesLineId", source = "sold.id")
    @Mapping(target = "lineNo", source = "sold.lineNo")
    @Mapping(target = "itemId", source = "sold.itemId")
    @Mapping(target = "itemName", source = "sold.itemName")
    @Mapping(target = "batchId", source = "sold.batch.id")
    @Mapping(target = "batchNo", source = "sold.batchNo")
    @Mapping(target = "expiryDate", source = "sold.expiryDate")
    @Mapping(target = "soldQty", source = "sold.qty", qualifiedByName = "money")
    @Mapping(target = "returnedQty", source = "returnedQty", qualifiedByName = "money")
    @Mapping(target = "returnableQty", source = "returnableQty", qualifiedByName = "money")
    @Mapping(target = "rate", source = "sold.rate", qualifiedByName = "money")
    @Mapping(target = "gstRate", source = "sold.gstRate", qualifiedByName = "money")
    ReturnableInvoiceLineResponse toReturnableLine(ReturnableLine line);

    SalesReturnReasonResponse toReason(LookupItem reason);

    SalesReturnSettleResponse toSettle(LookupItem mode);
}
