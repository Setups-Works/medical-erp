package com.setupsworks.marunthagam.modules.sales.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryRider;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryShift;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryVehicle;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryVehicleKind;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryZone;
import com.setupsworks.marunthagam.modules.sales.dto.response.FleetRiderResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.FleetShiftResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.FleetVehicleKindResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.FleetVehicleResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.FleetZoneResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.RiderPerformanceResponse;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryRiderRepository.Performance;

import org.mapstruct.Mapper;

@Mapper
public interface FleetMapper {

    FleetVehicleKindResponse toKind(DeliveryVehicleKind kind);

    FleetVehicleResponse toVehicle(DeliveryVehicle vehicle);

    FleetShiftResponse toShift(DeliveryShift shift);

    FleetZoneResponse toZone(DeliveryZone zone, List<String> pincodes);

    FleetRiderResponse toRider(DeliveryRider rider, Boolean onShift);

    RiderPerformanceResponse toPerformance(Performance performance);
}
