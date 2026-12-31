package com.setupsworks.marunthagam.modules.sales.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDraft;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;
import com.setupsworks.marunthagam.modules.sales.domain.SalesLine;
import com.setupsworks.marunthagam.modules.sales.domain.SalesPrintTemplate;
import com.setupsworks.marunthagam.modules.sales.domain.SalesServiceLine;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesInvoiceCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesInvoiceLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesInvoiceQuoteRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.WholesaleDispatchRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceCounterResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceCustomerResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailActionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailTotalsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceServiceLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceSummaryResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceTotalsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTemplateResponse;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReferenceRepository;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Amounts, percents and quantities of an invoice are shown with the 4 decimals they are stored with. */
@Mapper(uses = SalesText.class)
public interface SalesInvoiceMapper {

    @Mapping(target = "salesOrderId", ignore = true)
    InvoiceDraft toDraft(SalesInvoiceCreateRequest request);

    @Mapping(target = "agreedRate", ignore = true)
    @Mapping(target = "orderLineId", ignore = true)
    @Mapping(target = "orderFree", constant = "false")
    InvoiceDraft.Line toLine(SalesInvoiceLineRequest line);

    InvoiceDraft.Dispatch toDispatch(WholesaleDispatchRequest dispatch);

    @Mapping(target = "salesOrderId", ignore = true)
    @Mapping(target = "paymentMode", ignore = true)
    @Mapping(target = "printTemplate", ignore = true)
    @Mapping(target = "compositionScheme", constant = "false")
    @Mapping(target = "tcsPct", ignore = true)
    @Mapping(target = "tdsPct", ignore = true)
    @Mapping(target = "tdsAmount", ignore = true)
    @Mapping(target = "pharmacistId", ignore = true)
    @Mapping(target = "dispatch", ignore = true)
    @Mapping(target = "replacesDraftId", ignore = true)
    InvoiceDraft toDraft(SalesInvoiceQuoteRequest request);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "itemName", source = "item.name")
    @Mapping(target = "batchId", source = "batch.id")
    SalesLine.Goods toGoods(InvoiceReferenceRepository.ItemFacts item, InvoiceReferenceRepository.BatchFacts batch);

    SalesPrintTemplateResponse toTemplate(SalesPrintTemplate template);

    @Mapping(target = "docNo", expression = "java(\"DRAFT\".equals(row.getStatus()) ? null : row.getDocNo())")
    @Mapping(target = "gross", source = "gross", qualifiedByName = "rate")
    @Mapping(target = "discount", source = "discount", qualifiedByName = "rate")
    @Mapping(target = "taxable", source = "taxable", qualifiedByName = "rate")
    @Mapping(target = "tax", source = "tax", qualifiedByName = "rate")
    @Mapping(target = "roundOff", source = "roundOff", qualifiedByName = "rate")
    @Mapping(target = "net", source = "net", qualifiedByName = "rate")
    SalesInvoiceSummaryResponse toSummary(InvoiceReadRepository.InvoiceRow row);

    @Mapping(target = "netTotal", source = "netTotal", qualifiedByName = "rate")
    SalesInvoiceTotalsResponse toTotals(InvoiceReadRepository.ListTotals totals);

    @Mapping(target = "branchName", source = "names.branchName")
    @Mapping(target = "companyName", source = "names.companyName")
    @Mapping(target = "createdByName", source = "names.createdByName")
    @Mapping(target = "customer", expression = "java(toCustomer(invoice, names))")
    @Mapping(target = "paymentMode", source = "invoice.paymentModeLabel")
    @Mapping(target = "tcsPct", source = "invoice.withheld.tcsPct", qualifiedByName = "rate")
    @Mapping(target = "tcsAmount", source = "invoice.withheld.tcsAmount", qualifiedByName = "rate")
    @Mapping(target = "tdsPct", source = "invoice.withheld.tdsPct", qualifiedByName = "rate")
    @Mapping(target = "tdsAmount", source = "invoice.withheld.tdsAmount", qualifiedByName = "rate")
    @Mapping(target = "buyerDl", source = "invoice.drugLicences.buyerDlNo")
    @Mapping(target = "sellerDl", source = "invoice.drugLicences.sellerDlNo")
    @Mapping(target = "pharmacistId", source = "invoice.dispenser.pharmacistId")
    @Mapping(target = "pharmacistName", source = "invoice.dispenser.pharmacistName")
    @Mapping(target = "pharmacistRegNo", source = "invoice.dispenser.pharmacistRegNo")
    @Mapping(target = "pharmacistCouncilState", source = "invoice.dispenser.pharmacistCouncilState")
    @Mapping(target = "counter", expression = "java(toCounter(invoice, names))")
    SalesInvoiceDetailResponse toDetail(SalesInvoice invoice, InvoiceReadRepository.Names names, List<SalesInvoiceDetailActionResponse> actions);

    @Mapping(target = "partyId", source = "invoice.partyId")
    @Mapping(target = "name", source = "names.customerName")
    @Mapping(target = "gstin", source = "invoice.customerGstin")
    SalesInvoiceCustomerResponse toCustomer(SalesInvoice invoice, InvoiceReadRepository.Names names);

    @Mapping(target = "gross", source = "grossTotal", qualifiedByName = "rate")
    @Mapping(target = "discount", source = "discountTotal", qualifiedByName = "rate")
    @Mapping(target = "taxable", source = "taxableTotal", qualifiedByName = "rate")
    @Mapping(target = "cgst", source = "cgstTotal", qualifiedByName = "rate")
    @Mapping(target = "sgst", source = "sgstTotal", qualifiedByName = "rate")
    @Mapping(target = "igst", source = "igstTotal", qualifiedByName = "rate")
    @Mapping(target = "cess", source = "cessTotal", qualifiedByName = "rate")
    @Mapping(target = "roundOff", source = "roundOff", qualifiedByName = "rate")
    @Mapping(target = "net", source = "grandTotal", qualifiedByName = "rate")
    @Mapping(target = "tax", expression = "java(SalesText.rate(totals.cgstTotal().add(totals.sgstTotal()).add(totals.igstTotal()).add(totals.cessTotal())))")
    SalesInvoiceDetailTotalsResponse toTotals(SalesInvoice.Totals totals);

    @Mapping(target = "itemId", source = "goods.itemId")
    @Mapping(target = "itemName", source = "goods.itemName")
    @Mapping(target = "batchNo", source = "goods.batchNo")
    @Mapping(target = "expiryDate", source = "goods.expiryDate")
    @Mapping(target = "hsnCode", source = "goods.hsnCode")
    @Mapping(target = "mrp", source = "goods.mrp", qualifiedByName = "rate")
    @Mapping(target = "qty", source = "quantity.qty", qualifiedByName = "rate")
    @Mapping(target = "freeQty", source = "terms.freeQty", qualifiedByName = "rate")
    @Mapping(target = "rate", source = "amounts.rate", qualifiedByName = "rate")
    @Mapping(target = "discountPct", source = "amounts.discountPct", qualifiedByName = "rate")
    @Mapping(target = "discount", source = "amounts.discount", qualifiedByName = "rate")
    @Mapping(target = "gstRate", source = "amounts.gstRate", qualifiedByName = "rate")
    @Mapping(target = "taxable", source = "amounts.taxable", qualifiedByName = "rate")
    @Mapping(target = "cgst", source = "amounts.cgst", qualifiedByName = "rate")
    @Mapping(target = "sgst", source = "amounts.sgst", qualifiedByName = "rate")
    @Mapping(target = "igst", source = "amounts.igst", qualifiedByName = "rate")
    @Mapping(target = "lineTotal", source = "amounts.lineTotal", qualifiedByName = "rate")
    SalesInvoiceLineResponse toLine(SalesLine line);

    @Mapping(target = "mobile", source = "invoice.walkIn.walkinMobile")
    @Mapping(target = "age", source = "invoice.walkIn.walkinAge")
    @Mapping(target = "address", source = "invoice.walkIn.walkinAddress")
    @Mapping(target = "gender", source = "names.gender")
    @Mapping(target = "doctorName", source = "invoice.doctorName")
    @Mapping(target = "placeOfSupply", source = "names.placeOfSupply")
    @Mapping(target = "servicesTotal", source = "invoice.totals.servicesTotal", qualifiedByName = "rate")
    SalesInvoiceCounterResponse toCounter(SalesInvoice invoice, InvoiceReadRepository.Names names);

    @Mapping(target = "name", source = "service.name")
    @Mapping(target = "sacCode", source = "service.sacCode")
    @Mapping(target = "qty", source = "service.qty", qualifiedByName = "rate")
    @Mapping(target = "rate", source = "service.rate", qualifiedByName = "rate")
    @Mapping(target = "gstRate", source = "service.gstRate", qualifiedByName = "rate")
    @Mapping(target = "taxable", source = "service.taxable", qualifiedByName = "rate")
    @Mapping(target = "cgst", source = "service.cgst", qualifiedByName = "rate")
    @Mapping(target = "sgst", source = "service.sgst", qualifiedByName = "rate")
    @Mapping(target = "igst", source = "service.igst", qualifiedByName = "rate")
    @Mapping(target = "lineTotal", source = "service.lineTotal", qualifiedByName = "rate")
    SalesInvoiceServiceLineResponse toServiceLine(SalesServiceLine line);
}
