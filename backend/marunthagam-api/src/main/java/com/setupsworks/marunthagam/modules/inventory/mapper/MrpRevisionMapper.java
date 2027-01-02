package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.inventory.dto.response.ItemPriceEntryResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.MrpRevisionLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.MrpRevisionResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionQueries.Line;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionQueries.Price;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionQueries.Revision;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface MrpRevisionMapper {

    @Mapping(target = "newMrp", source = "revision.newMrp", qualifiedByName = "four")
    @Mapping(target = "newPtr", source = "revision.newPtr", qualifiedByName = "four")
    @Mapping(target = "newPts", source = "revision.newPts", qualifiedByName = "four")
    MrpRevisionResponse toResponse(Revision revision, List<MrpRevisionLineResponse> lines);

    @Mapping(target = "oldMrp", source = "oldMrp", qualifiedByName = "four")
    @Mapping(target = "newMrp", source = "newMrp", qualifiedByName = "four")
    @Mapping(target = "oldPtr", source = "oldPtr", qualifiedByName = "four")
    @Mapping(target = "newPtr", source = "newPtr", qualifiedByName = "four")
    @Mapping(target = "qtyOnHand", source = "qty", qualifiedByName = "four")
    MrpRevisionLineResponse toLine(Line line);

    @Mapping(target = "oldMrp", source = "oldMrp", qualifiedByName = "four")
    @Mapping(target = "mrp", source = "mrp", qualifiedByName = "four")
    ItemPriceEntryResponse toPrice(Price price);
}
