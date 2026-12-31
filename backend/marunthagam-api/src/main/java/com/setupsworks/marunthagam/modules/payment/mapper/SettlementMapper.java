package com.setupsworks.marunthagam.modules.payment.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.payment.api.CollectorScope;
import com.setupsworks.marunthagam.modules.payment.api.CustomerOpenInvoices;
import com.setupsworks.marunthagam.modules.payment.domain.CustomerReceipt;
import com.setupsworks.marunthagam.modules.payment.domain.CustomerReceiptAllocation;
import com.setupsworks.marunthagam.modules.payment.domain.SupplierPayment;
import com.setupsworks.marunthagam.modules.payment.domain.SupplierPaymentAllocation;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionCustomerResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionInvoiceResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CustomerReceiptDetailResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CustomerReceiptSummaryResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.SupplierPaymentDetailResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.SupplierPaymentSummaryResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Payments to suppliers and receipts from customers. The names of branch, party and person come from other modules. */
@Mapper(uses = AmountText.class)
public interface SettlementMapper {

    @Mapping(target = ".", source = "d.cheque")
    @Mapping(target = "supplierId", source = "d.partyId")
    @Mapping(target = "paymentDate", source = "d.docDate")
    @Mapping(target = "pdc", source = "d.postDated")
    @Mapping(target = "amount", source = "d.amount", qualifiedByName = "fourDecimals")
    @Mapping(target = "allocated", source = "allocated", qualifiedByName = "fourDecimals")
    @Mapping(target = "onAccount", source = "onAccount", qualifiedByName = "fourDecimals")
    SupplierPaymentSummaryResponse toSummary(SupplierPayment d, String branchName, String supplierName,
            BigDecimal allocated, BigDecimal onAccount);

    @Mapping(target = ".", source = "d.cheque")
    @Mapping(target = "supplierId", source = "d.partyId")
    @Mapping(target = "paymentDate", source = "d.docDate")
    @Mapping(target = "pdc", source = "d.postDated")
    @Mapping(target = "amount", source = "d.amount", qualifiedByName = "fourDecimals")
    @Mapping(target = "allocated", source = "allocated", qualifiedByName = "fourDecimals")
    @Mapping(target = "onAccount", source = "onAccount", qualifiedByName = "fourDecimals")
    SupplierPaymentDetailResponse toDetail(SupplierPayment d, String branchName, String supplierName,
            BigDecimal allocated, BigDecimal onAccount, String createdByName,
            List<SupplierPaymentDetailResponse.Allocation> allocations);

    /** {@code docNo} and {@code docDate} are the bill's; null when it can't be found any more. */
    @Mapping(target = "amount", source = "a.amount", qualifiedByName = "fourDecimals")
    SupplierPaymentDetailResponse.Allocation toLine(SupplierPaymentAllocation a, String docNo, LocalDate docDate);

    @Mapping(target = ".", source = "d.cheque")
    @Mapping(target = "customerId", source = "d.partyId")
    @Mapping(target = "receiptDate", source = "d.docDate")
    @Mapping(target = "pdc", source = "d.postDated")
    @Mapping(target = "amount", source = "d.amount", qualifiedByName = "fourDecimals")
    @Mapping(target = "allocated", source = "allocated", qualifiedByName = "fourDecimals")
    @Mapping(target = "onAccount", source = "onAccount", qualifiedByName = "fourDecimals")
    CustomerReceiptSummaryResponse toSummary(CustomerReceipt d, String branchName, String customerName,
            BigDecimal allocated, BigDecimal onAccount);

    @Mapping(target = ".", source = "d.cheque")
    @Mapping(target = "customerId", source = "d.partyId")
    @Mapping(target = "receiptDate", source = "d.docDate")
    @Mapping(target = "pdc", source = "d.postDated")
    @Mapping(target = "amount", source = "d.amount", qualifiedByName = "fourDecimals")
    @Mapping(target = "allocated", source = "allocated", qualifiedByName = "fourDecimals")
    @Mapping(target = "onAccount", source = "onAccount", qualifiedByName = "fourDecimals")
    CustomerReceiptDetailResponse toDetail(CustomerReceipt d, String branchName, String customerName,
            BigDecimal allocated, BigDecimal onAccount, String createdByName,
            List<CustomerReceiptAllocation> allocations);

    @Mapping(target = "amount", qualifiedByName = "fourDecimals")
    CustomerReceiptDetailResponse.Allocation toLine(CustomerReceiptAllocation a);

    CollectionCustomerResponse toResponse(CollectorScope.Customer customer);

    @Mapping(target = "open", qualifiedByName = "fourDecimals")
    CollectionInvoiceResponse toResponse(CustomerOpenInvoices.Open invoice);
}
