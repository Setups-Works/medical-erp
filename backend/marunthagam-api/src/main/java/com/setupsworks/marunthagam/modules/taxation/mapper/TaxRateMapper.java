package com.setupsworks.marunthagam.modules.taxation.mapper;

import com.setupsworks.marunthagam.modules.taxation.domain.HsnTax;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRate;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRatePreset;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnRateResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.TaxRatePresetResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.TaxRateResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: how many HSN codes use a rate is counted by the service. */
@Mapper(uses = Percent.class)
public interface TaxRateMapper {

    TaxRateResponse toResponse(TaxRate rate, long inUse);

    TaxRatePresetResponse toPreset(TaxRatePreset preset);

    @Mapping(target = "taxRateId", source = "taxRate.id")
    @Mapping(target = "rate", source = "taxRate.rate")
    @Mapping(target = "cess", source = "taxRate.cess")
    HsnRateResponse toResponse(HsnTax code);
}
