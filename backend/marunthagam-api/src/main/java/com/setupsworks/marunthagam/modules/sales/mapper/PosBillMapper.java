package com.setupsworks.marunthagam.modules.sales.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;
import com.setupsworks.marunthagam.modules.pricing.api.Offers;
import com.setupsworks.marunthagam.modules.sales.domain.CardTerminal;
import com.setupsworks.marunthagam.modules.sales.domain.CounterBill;
import com.setupsworks.marunthagam.modules.sales.domain.PosMaths;
import com.setupsworks.marunthagam.modules.sales.domain.PricedLine;
import com.setupsworks.marunthagam.modules.sales.domain.SalePharmacist;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;
import com.setupsworks.marunthagam.modules.sales.domain.SalesLine;
import com.setupsworks.marunthagam.modules.sales.domain.SalesServiceLine;
import com.setupsworks.marunthagam.modules.sales.dto.request.PosBillRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosBatchResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosBillResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosCardTerminalResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosItemResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosLastLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosLastRateResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosOfferResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosOptionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosPharmacistResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosRepeatWalkInResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosServiceResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosTotalsResponse;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface PosBillMapper {

    @Mapping(target = "withOffers", constant = "true")
    @Mapping(target = "withLines", ignore = true)
    @Mapping(target = "withSafetyConfirmed", ignore = true)
    CounterBill toBill(PosBillRequest request);

    @Mapping(target = "grandTotal", source = "bill.totals.grandTotal", qualifiedByName = "amount")
    @Mapping(target = "tendered", source = "bill.totals.tenderedTotal", qualifiedByName = "amount")
    @Mapping(target = "changeDue", source = "bill.totals.changeDue", qualifiedByName = "amount")
    @Mapping(target = "paymentLabel", source = "bill.paymentModeLabel")
    PosBillResponse toBill(SalesInvoice bill, boolean replayed);

    PosOptionResponse toOption(LookupLists.LookupItem option);

    PosPharmacistResponse toPharmacist(SalePharmacist pharmacist);

    PosCardTerminalResponse toTerminal(CardTerminal terminal);

    @Mapping(target = "mrp", source = "batch.mrp", qualifiedByName = "amount")
    @Mapping(target = "rate", source = "packRate", qualifiedByName = "amount")
    @Mapping(target = "onHandQty", source = "batch.onHandQty", qualifiedByName = "plain")
    PosBatchResponse toBatch(SaleStock.Batch batch, BigDecimal packRate, String suggestedDiscountPct);

    @Mapping(target = "itemId", source = "line.goods.itemId")
    @Mapping(target = "itemName", source = "line.goods.itemName")
    @Mapping(target = "qty", source = "line.quantity.qty", qualifiedByName = "plain")
    @Mapping(target = "looseQty", source = "line.quantity.looseQty", qualifiedByName = "plain")
    @Mapping(target = "discountPct", source = "line.amounts.discountPct", qualifiedByName = "plain")
    @Mapping(target = "item", source = "today")
    PosLastLineResponse toLastLine(SalesLine line, PosItemResponse today);

    @Mapping(target = "rate", source = "rate", qualifiedByName = "amount")
    @Mapping(target = "discountPct", source = "discountPct", qualifiedByName = "plain")
    PosLastRateResponse toLastRate(SalesInvoiceRepository.LastRate rate);

    @Mapping(target = "total", source = "total", qualifiedByName = "amount")
    PosRepeatWalkInResponse toRepeatWalkIn(SalesInvoiceRepository.RepeatWalkIn person);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "packLabel", source = "item.packLabel")
    @Mapping(target = "manufacturerName", source = "item.manufacturerName")
    @Mapping(target = "hsnCode", source = "item.hsnCode")
    @Mapping(target = "schedule", source = "item.schedule")
    @Mapping(target = "batchId", source = "batch.id")
    @Mapping(target = "batchNo", source = "batch.batchNo")
    @Mapping(target = "expiryDate", source = "batch.expiryDate")
    @Mapping(target = "mrp", source = "batch.mrp", qualifiedByName = "amount")
    @Mapping(target = "qty", source = "priced.stockPacks", qualifiedByName = "plain")
    @Mapping(target = "looseQty", source = "looseQty", qualifiedByName = "plain")
    @Mapping(target = "rate", source = "priced.unitRate", qualifiedByName = "plain")
    @Mapping(target = "discountPct", source = "discountPct", qualifiedByName = "plain")
    @Mapping(target = "discount", source = "priced.itemDiscount", qualifiedByName = "amount")
    @Mapping(target = "billDiscount", source = "priced.billDiscount", qualifiedByName = "amount")
    @Mapping(target = "offerDiscount", source = "priced.offerDiscount", qualifiedByName = "amount")
    @Mapping(target = "taxable", source = "priced.taxable", qualifiedByName = "amount")
    @Mapping(target = "gstRate", source = "gstRate", qualifiedByName = "plain")
    @Mapping(target = "gst", expression = "java(SalesText.amount(line.gst()))")
    @Mapping(target = "cess", source = "priced.cess", qualifiedByName = "amount")
    @Mapping(target = "total", source = "priced.total", qualifiedByName = "amount")
    PosLineResponse toLine(PricedLine line);

    @Mapping(target = "rate", source = "rate", qualifiedByName = "amount")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "amount")
    @Mapping(target = "gstRate", source = "gstRate", qualifiedByName = "plain")
    @Mapping(target = "gst", expression = "java(SalesText.amount(service.cgst().add(service.sgst()).add(service.igst())))")
    @Mapping(target = "total", source = "lineTotal", qualifiedByName = "amount")
    PosServiceResponse toService(SalesServiceLine.Service service);

    @Mapping(target = "discount", source = "discount", qualifiedByName = "amount")
    PosOfferResponse toOffer(Offers.Applied offer);

    @Mapping(target = "subTotal", source = "totals.gross", qualifiedByName = "amount")
    @Mapping(target = "itemDiscount", source = "totals.itemDiscount", qualifiedByName = "amount")
    @Mapping(target = "billDiscount", source = "totals.billDiscount", qualifiedByName = "amount")
    @Mapping(target = "offerDiscount", source = "totals.offerDiscount", qualifiedByName = "amount")
    @Mapping(target = "taxable", source = "totals.taxable", qualifiedByName = "amount")
    @Mapping(target = "cgst", source = "totals.cgst", qualifiedByName = "amount")
    @Mapping(target = "sgst", source = "totals.sgst", qualifiedByName = "amount")
    @Mapping(target = "igst", source = "totals.igst", qualifiedByName = "amount")
    @Mapping(target = "cess", source = "totals.cess", qualifiedByName = "amount")
    @Mapping(target = "roundOff", source = "totals.roundOff", qualifiedByName = "amount")
    @Mapping(target = "grandTotal", source = "totals.grandTotal", qualifiedByName = "amount")
    @Mapping(target = "services", source = "services", qualifiedByName = "amount")
    PosTotalsResponse toTotals(PosMaths.Totals totals, BigDecimal services);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "batchId", source = "batch.id")
    @Mapping(target = "batchNo", source = "batch.batchNo")
    @Mapping(target = "expiryDate", source = "batch.expiryDate")
    @Mapping(target = "mrp", source = "batch.mrp")
    @Mapping(target = "hsnCode", source = "item.hsnCode")
    @Mapping(target = "manufacturerName", source = "item.manufacturerName")
    @Mapping(target = "packLabel", source = "item.packLabel")
    @Mapping(target = "scheduleCode", source = "item.schedule")
    SalesLine.Goods toGoods(PricedLine line);

    @Mapping(target = "rate", source = "priced.unitRate")
    @Mapping(target = "discount", expression = "java(line.priced().itemDiscount().add(line.priced().offerDiscount()).add(line.priced().billDiscount()))")
    @Mapping(target = "billDiscount", source = "priced.billDiscount")
    @Mapping(target = "offerDiscount", source = "priced.offerDiscount")
    @Mapping(target = "taxable", source = "priced.taxable")
    @Mapping(target = "cgst", source = "priced.cgst")
    @Mapping(target = "sgst", source = "priced.sgst")
    @Mapping(target = "igst", source = "priced.igst")
    @Mapping(target = "cess", source = "priced.cess")
    @Mapping(target = "lineTotal", source = "priced.total")
    SalesLine.Amounts toAmounts(PricedLine line);
}
