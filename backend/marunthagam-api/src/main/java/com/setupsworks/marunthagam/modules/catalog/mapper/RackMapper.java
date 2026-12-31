package com.setupsworks.marunthagam.modules.catalog.mapper;

import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.Rack;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemRacksResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.RackItemPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.RackResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: the branch name and the count are looked up by the service. */
@Mapper
public interface RackMapper {

    RackResponse toResponse(Rack rack, String branchName, long itemCount);

    @Mapping(target = "itemId", source = "id")
    @Mapping(target = "itemCode", source = "code")
    @Mapping(target = "itemName", source = "name")
    RackItemPageResponse.RackItem toRackItem(Item item);

    @Mapping(target = "rackId", source = "rack.id")
    @Mapping(target = "rackCode", source = "rack.code")
    @Mapping(target = "rackName", source = "rack.name")
    ItemRacksResponse.Place toPlace(Rack rack, String branchName);
}
