package com.setupsworks.marunthagam.modules.catalog.mapper;

import com.setupsworks.marunthagam.modules.catalog.domain.BulkUpdateJob;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BulkUpdateResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: the shown number and the people's names are looked up by the service. */
@Mapper
public interface BulkUpdateMapper {

    @Mapping(target = "number", source = "shownNumber")
    @Mapping(target = "createdByName", source = "creator")
    @Mapping(target = "approvedByName", source = "approver")
    @Mapping(target = "rejectedByName", source = "rejecter")
    BulkUpdateResponse toResponse(BulkUpdateJob job, String shownNumber, String creator, String approver,
            String rejecter);
}
