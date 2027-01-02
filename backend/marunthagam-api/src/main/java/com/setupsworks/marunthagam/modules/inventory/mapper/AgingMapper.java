package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.inventory.dto.response.AgingBucketResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.AgingCellResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.AgingRowResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.AgingQueries.BucketTotal;
import com.setupsworks.marunthagam.modules.inventory.repository.AgingQueries.Cell;
import com.setupsworks.marunthagam.modules.inventory.repository.AgingQueries.ItemTotal;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface AgingMapper {

    @Mapping(target = "qty", qualifiedByName = "plain", source = "item.qty")
    @Mapping(target = "value", qualifiedByName = "two", source = "item.value")
    AgingRowResponse toRow(ItemTotal item, List<AgingCellResponse> cells);

    @Mapping(target = "index", source = "bucket")
    @Mapping(target = "qty", qualifiedByName = "plain")
    @Mapping(target = "value", qualifiedByName = "two")
    AgingCellResponse toCell(Cell cell);

    @Mapping(target = "index", source = "total.bucket")
    @Mapping(target = "qty", qualifiedByName = "plain", source = "total.qty")
    @Mapping(target = "value", qualifiedByName = "two", source = "total.value")
    AgingBucketResponse toBucket(BucketTotal total, String label);
}
