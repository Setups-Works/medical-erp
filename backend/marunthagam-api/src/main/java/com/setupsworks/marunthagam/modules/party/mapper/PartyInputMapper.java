package com.setupsworks.marunthagam.modules.party.mapper;

import java.util.Locale;

import com.setupsworks.marunthagam.modules.party.domain.ContactPerson;
import com.setupsworks.marunthagam.modules.party.domain.PartyAddress;
import com.setupsworks.marunthagam.modules.party.domain.PartyLicence;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyAddressRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyContactRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyLicenceRequest;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/** Texts are trimmed and a blank one means "not given". */
@Mapper
public interface PartyInputMapper {

    @Mapping(target = "email", qualifiedByName = "lowerCase")
    ContactPerson.Details toDetails(PartyContactRequest contact);

    PartyAddress.Details toDetails(PartyAddressRequest address);

    PartyLicence.Details toDetails(PartyLicenceRequest licence);

    default String tidy(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    @Named("lowerCase")
    default String lowerCase(String text) {
        String tidy = tidy(text);
        return tidy == null ? null : tidy.toLowerCase(Locale.ROOT);
    }
}
