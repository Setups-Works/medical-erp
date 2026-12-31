package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.DocumentMaster;
import com.setupsworks.marunthagam.modules.sales.domain.MasterDetails;
import com.setupsworks.marunthagam.modules.sales.dto.response.DocumentMasterResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesChoiceResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface DocumentMasterMapper {

    @Mapping(target = "commissionPercent", source = "d.commissionPercent", qualifiedByName = "exact")
    @Mapping(target = "name", source = "d.name")
    @Mapping(target = "active", source = "d.active")
    @Mapping(target = "id", source = "master.id")
    DocumentMasterResponse toResponse(DocumentMaster master, MasterDetails d);

    default DocumentMasterResponse toResponse(DocumentMaster master) {
        return toResponse(master, master.details());
    }

    /** What a customer's setup offers. */
    SalesChoiceResponse toChoice(DocumentMaster master);
}
