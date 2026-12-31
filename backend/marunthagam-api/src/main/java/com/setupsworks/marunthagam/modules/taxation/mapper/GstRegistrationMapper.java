package com.setupsworks.marunthagam.modules.taxation.mapper;

import com.setupsworks.marunthagam.modules.taxation.dto.response.GstRegistrationResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory.CompanyRegistration;

import org.mapstruct.Mapper;

/** The companies of the tenancy module as this page answers them. */
@Mapper
public interface GstRegistrationMapper {

    GstRegistrationResponse toResponse(CompanyRegistration company);
}
