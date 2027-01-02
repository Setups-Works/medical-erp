package com.setupsworks.marunthagam.modules.purchase.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseGstFacts.InvoiceFacts;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseGstFacts.LineFacts;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseGstRepository;

import org.mapstruct.Mapper;

@Mapper
public interface PurchaseGstMapper {

    InvoiceFacts toInvoice(PurchaseGstRepository.Header header, List<PurchaseGstRepository.Line> lines);

    LineFacts toLine(PurchaseGstRepository.Line line);
}
