package com.setupsworks.marunthagam.modules.catalog.mapper;

import com.setupsworks.marunthagam.modules.catalog.dto.response.DrugReferenceResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ReferenceProductResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ReferenceSearchResponse;
import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** The outside data sources' answers as this module's JSON. */
@Mapper
public interface MedicineReferenceMapper {

    ReferenceSearchResponse toResponse(MedicineReference.SearchResult result, String source);

    ReferenceProductResponse toResponse(MedicineReference.Product product);

    @Mapping(target = "dosage", source = "leaflet.dosage")
    @Mapping(target = "boxedWarning", source = "leaflet.boxedWarning")
    @Mapping(target = "contraindications", source = "leaflet.contraindications")
    @Mapping(target = "interactions", source = "leaflet.interactions")
    @Mapping(target = "pregnancy", source = "leaflet.pregnancy")
    @Mapping(target = "storage", source = "leaflet.storage")
    DrugReferenceResponse.Leaflet toLeaflet(DrugLabelReference.Label label);
}
