package com.setupsworks.marunthagam.modules.compliance.mapper;

import com.setupsworks.marunthagam.modules.compliance.domain.Doctor;
import com.setupsworks.marunthagam.modules.compliance.dto.response.DoctorResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: the state names are looked up by the service. */
@Mapper
public interface DoctorMapper {

    @Mapping(target = ".", source = "doctor.details")
    DoctorResponse toResponse(Doctor doctor, String councilStateName, String stateName);
}
