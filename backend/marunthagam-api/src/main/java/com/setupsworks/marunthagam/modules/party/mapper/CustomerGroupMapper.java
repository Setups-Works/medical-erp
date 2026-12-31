package com.setupsworks.marunthagam.modules.party.mapper;

import com.setupsworks.marunthagam.modules.party.domain.CustomerGroup;
import com.setupsworks.marunthagam.modules.party.domain.CustomerGroupType;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerGroupOptionsResponse.GroupTypeOption;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerGroupResponse;

import org.mapstruct.Mapper;

/** Copies fields only: the count and the price list's name are looked up by the service. */
@Mapper(uses = TwoDecimals.class)
public interface CustomerGroupMapper {

    CustomerGroupResponse toResponse(CustomerGroup group, long customers, String priceListName);

    GroupTypeOption toOption(CustomerGroupType type);
}
