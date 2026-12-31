package com.setupsworks.marunthagam.modules.party.mapper;

import com.setupsworks.marunthagam.modules.party.domain.PartyRoleLink;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRoleLinkResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface PartyRoleLinkMapper {

    @Mapping(target = "supplierId", source = "supplier.id")
    @Mapping(target = "supplierName", source = "supplier.name")
    @Mapping(target = "customerId", source = "customer.id")
    @Mapping(target = "customerName", source = "customer.name")
    PartyRoleLinkResponse toResponse(PartyRoleLink link);
}
