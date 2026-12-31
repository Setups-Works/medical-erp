package com.setupsworks.marunthagam.modules.compliance.mapper;

import com.setupsworks.marunthagam.modules.compliance.domain.CustomerHealth;
import com.setupsworks.marunthagam.modules.compliance.domain.HealthProfile;
import com.setupsworks.marunthagam.modules.compliance.dto.response.HealthResponse;

import org.mapstruct.Mapper;

/** Copies fields only: the service has already opened the profile and logged who reads it. */
@Mapper
public interface CustomerHealthMapper {

    HealthResponse toResponse(HealthProfile profile, CustomerHealth health);
}
