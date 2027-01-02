package com.setupsworks.marunthagam.modules.purchase.mapper;

import java.util.Map;

import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierOfferLineResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierOfferListResponse;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferListRepository.ListRow;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferRepository.OfferRow;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface SupplierOfferMapper {

    SupplierOfferListResponse toList(ListRow list, boolean expired, Map<String, String> columns);

    @Mapping(target = "rate", source = "rate", qualifiedByName = "plain")
    @Mapping(target = "discountPct", source = "discountPct", qualifiedByName = "plain")
    @Mapping(target = "schemeBuy", source = "schemeBuy", qualifiedByName = "plain")
    @Mapping(target = "schemeFree", source = "schemeFree", qualifiedByName = "plain")
    @Mapping(target = "stockQty", source = "stockQty", qualifiedByName = "plain")
    SupplierOfferLineResponse toLine(OfferRow line);
}
