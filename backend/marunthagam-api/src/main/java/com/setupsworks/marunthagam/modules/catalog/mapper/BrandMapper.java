package com.setupsworks.marunthagam.modules.catalog.mapper;

import com.setupsworks.marunthagam.modules.catalog.domain.Brand;
import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BrandOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BrandResponse;

import org.mapstruct.Mapper;

/** Copies fields only: the names and the count are looked up by the service. */
@Mapper
public interface BrandMapper {

    BrandResponse toResponse(Brand brand, String manufacturerName, String marketerName, long itemCount);

    BrandOptionsResponse.Maker toOption(Manufacturer manufacturer);
}
