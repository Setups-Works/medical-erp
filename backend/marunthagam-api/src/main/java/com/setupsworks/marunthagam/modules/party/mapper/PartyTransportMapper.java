package com.setupsworks.marunthagam.modules.party.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory.TransporterRef;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyTransportResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface PartyTransportMapper {

    /** {@code transporter}: null when none is set (or it can't be found any more). */
    @Mapping(target = "partyId", source = "party.id")
    @Mapping(target = "version", source = "party.version")
    @Mapping(target = "transporterId", source = "party.transporterId")
    @Mapping(target = "transporterName", source = "transporter.name")
    @Mapping(target = "transporterActive", source = "transporter.active")
    PartyTransportResponse toResponse(Party party, TransporterRef transporter, boolean enabled,
            String transportModeLabel, String vehicleTypeLabel, List<LookupItem> transportModes,
            List<LookupItem> vehicleTypes);
}
