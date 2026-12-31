package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallan;
import com.setupsworks.marunthagam.modules.sales.dto.response.PodRowResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ShipmentRowResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface ChallanParcelMapper {

    PodRowResponse toPod(DeliveryChallan challan, String state, int days);

    @Mapping(target = "stage", source = "challan.status")
    ShipmentRowResponse toShipment(DeliveryChallan challan, int days, boolean late);
}
