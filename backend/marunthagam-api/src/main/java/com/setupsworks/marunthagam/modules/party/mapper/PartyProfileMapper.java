package com.setupsworks.marunthagam.modules.party.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.party.domain.ContactPerson;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyAddress;
import com.setupsworks.marunthagam.modules.party.domain.PartyLicence;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyProfileResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface PartyProfileMapper {

    @Mapping(target = "creditLimit", expression = "java(TwoDecimals.text(party.getCreditLimit()))")
    @Mapping(target = "gstStatus", source = "party.gst.status")
    @Mapping(target = "gstLegalName", source = "party.gst.legalName")
    @Mapping(target = "gstCheckedAt", source = "party.gst.checkedAt")
    PartyProfileResponse toResponse(Party party, List<ContactPerson> contacts, List<PartyAddress> addresses,
            List<PartyLicence> licences);

    PartyProfileResponse.Contact toContact(ContactPerson contact);

    PartyProfileResponse.Address toAddress(PartyAddress address);

    @Mapping(target = "hasScan", expression = "java(licence.getScanFileId() != null)")
    PartyProfileResponse.Licence toLicence(PartyLicence licence);
}
