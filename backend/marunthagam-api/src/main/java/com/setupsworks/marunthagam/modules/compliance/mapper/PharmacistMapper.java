package com.setupsworks.marunthagam.modules.compliance.mapper;

import com.setupsworks.marunthagam.modules.compliance.domain.Pharmacist;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PharmacistPageResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PharmacistResponse;
import com.setupsworks.marunthagam.modules.compliance.repository.PharmacistRepository;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: names and the expiry mark come from the service. */
@Mapper
public interface PharmacistMapper {

    @Mapping(target = ".", source = "pharmacist.details")
    @Mapping(target = "status", expression = "java(pharmacist.getDetails().active() ? \"ACTIVE\" : \"INACTIVE\")")
    PharmacistResponse toResponse(Pharmacist pharmacist, String councilStateName, String branchName, String expiry,
            String userName, boolean mine);

    PharmacistPageResponse.Summary toSummary(PharmacistRepository.Counts counts);
}
