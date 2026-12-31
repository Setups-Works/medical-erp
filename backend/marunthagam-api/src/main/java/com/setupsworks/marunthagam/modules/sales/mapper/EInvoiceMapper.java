package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.dto.response.EInvoiceRowResponse;
import com.setupsworks.marunthagam.modules.sales.repository.EInvoiceRepository.EInvoiceRow;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface EInvoiceMapper {

    @Mapping(target = "grandTotal", source = "grandTotal", qualifiedByName = "amount")
    EInvoiceRowResponse toRow(EInvoiceRow row);
}
