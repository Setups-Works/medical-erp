package com.setupsworks.marunthagam.modules.compliance.mapper;

import com.setupsworks.marunthagam.modules.compliance.dto.response.OwnLicenceRowResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PartyLicenceRowResponse;
import com.setupsworks.marunthagam.modules.party.api.PartyLicences;
import com.setupsworks.marunthagam.modules.tenancy.api.OwnLicences;

import org.mapstruct.Mapper;

/** Copies fields only: the status and the days left come from the service. */
@Mapper
public interface LicenceRegisterMapper {

    OwnLicenceRowResponse toOwnRow(OwnLicences.OwnLicence licence, String status, Long daysLeft);

    PartyLicenceRowResponse toPartyRow(PartyLicences.PartyLicence licence, String status, long daysLeft);
}
