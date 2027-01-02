package com.setupsworks.marunthagam.modules.purchase.mapper;

import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PriceSupplierResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierPriceResponse;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierItemRateRepository.PriceRow;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface SupplierPriceMapper {

    @Mapping(target = "version", source = "rateVersion")
    @Mapping(target = "agreedUpdatedAt", source = "rateUpdatedAt")
    @Mapping(target = "agreedRate", source = "agreedRate", qualifiedByName = "four")
    @Mapping(target = "lastRate", source = "lastRate", qualifiedByName = "four")
    SupplierPriceResponse toResponse(PriceRow row);

    PriceSupplierResponse toSupplier(SupplierRef supplier);
}
