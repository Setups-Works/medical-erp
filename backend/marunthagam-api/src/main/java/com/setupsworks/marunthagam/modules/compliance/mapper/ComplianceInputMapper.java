package com.setupsworks.marunthagam.modules.compliance.mapper;

import com.setupsworks.marunthagam.modules.compliance.domain.DoctorDetails;
import com.setupsworks.marunthagam.modules.compliance.domain.DoctorRules;
import com.setupsworks.marunthagam.modules.compliance.domain.PharmacistDetails;
import com.setupsworks.marunthagam.modules.compliance.dto.request.DoctorRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.PharmacistRequest;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Texts are trimmed with runs of spaces collapsed, and a blank one means "not given". */
@Mapper
public interface ComplianceInputMapper {

    /** A new doctor is active, whatever the request says. */
    @Mapping(target = "active", constant = "true")
    DoctorDetails toNew(DoctorRequest request);

    @Mapping(target = "active", defaultValue = "true")
    DoctorDetails toChanged(DoctorRequest request);

    /** A new pharmacist is active, whatever the request says. */
    @Mapping(target = "active", constant = "true")
    PharmacistDetails toNew(PharmacistRequest request);

    @Mapping(target = "active", defaultValue = "true")
    PharmacistDetails toChanged(PharmacistRequest request);

    default String tidy(String text) {
        return DoctorRules.tidy(text);
    }
}
