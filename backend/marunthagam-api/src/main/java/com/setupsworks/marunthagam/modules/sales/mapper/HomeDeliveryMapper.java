package com.setupsworks.marunthagam.modules.sales.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryOrder;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryOrderEvent;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryRider;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryOrderResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryRiderResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryTrackingStepResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface HomeDeliveryMapper {

    DeliveryRiderResponse toRider(DeliveryRider rider, BigDecimal cashHeld, String shiftName, Boolean onShift);

    @Mapping(target = "settled", expression = "java(order.getSettlementId() != null)")
    DeliveryOrderResponse toOrder(DeliveryOrder order, String riderName, String zoneName);

    DeliveryTrackingStepResponse toStep(DeliveryOrderEvent event);
}
