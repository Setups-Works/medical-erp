package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceVerificationResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintCopyResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintEInvoiceResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintLetterheadResponse;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository.InvoiceFacts;
import com.setupsworks.marunthagam.modules.sales.repository.SalesPrintLogRepository;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface SalesPrintMapper {

    @Mapping(target = "duplicate", expression = "java(copy.getCopyNo() > 1)")
    SalesPrintCopyResponse toCopy(SalesPrintLogRepository.PrintedCopy copy);

    SalesPrintLetterheadResponse toLetterhead(InvoiceReadRepository.Letterhead letterhead);

    SalesPrintEInvoiceResponse toEInvoice(InvoiceReadRepository.InvoiceFacts facts);

    @Mapping(target = "net", source = "net", qualifiedByName = "rate")
    SalesInvoiceVerificationResponse toVerification(InvoiceReadRepository.Verified invoice);
}
