package com.setupsworks.marunthagam.modules.compliance.mapper;

import com.setupsworks.marunthagam.modules.compliance.dto.response.ControlledStockRowResponse;
import com.setupsworks.marunthagam.modules.compliance.repository.ControlledStockRepository;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface ControlledStockMapper {

    @Mapping(target = "date", source = "day")
    @Mapping(target = "branch", source = "branchName")
    @Mapping(target = "item", source = "itemName")
    @Mapping(target = "type", source = "movementType")
    @Mapping(target = "inward", expression = "java(movement.getQtyChange().signum() > 0 ? movement.getQtyChange() : null)")
    @Mapping(target = "outward",
            expression = "java(movement.getQtyChange().signum() < 0 ? movement.getQtyChange().negate() : null)")
    ControlledStockRowResponse toRow(ControlledStockRepository.Movement movement);
}
