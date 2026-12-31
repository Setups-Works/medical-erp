package com.setupsworks.marunthagam.modules.catalog.mapper;

import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ManufacturerResponse;

import org.mapstruct.Mapper;

/** Copies fields only: the counts are looked up by the service. */
@Mapper
public interface ManufacturerMapper {

    /** Not named "manufacturer": MapStruct would take the parameter itself for the flag of that name. */
    ManufacturerResponse toResponse(Manufacturer company, long brandCount, long itemCount);
}
