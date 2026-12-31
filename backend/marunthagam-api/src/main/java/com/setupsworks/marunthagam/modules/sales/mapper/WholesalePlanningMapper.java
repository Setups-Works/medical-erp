package com.setupsworks.marunthagam.modules.sales.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryTrip;
import com.setupsworks.marunthagam.modules.sales.domain.SchemeClaim;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryTripResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SchemeClaimResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SchemeGivenResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.TripChallanResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.TripPickLineResponse;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryTripRepository.PickLine;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryTripRepository.TripChallan;
import com.setupsworks.marunthagam.modules.sales.repository.SchemeClaimRepository.Given;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface WholesalePlanningMapper {

    @Mapping(target = "pickList", source = "picks")
    DeliveryTripResponse toTrip(DeliveryTrip trip, List<TripChallan> challans, List<PickLine> picks);

    TripChallanResponse toChallan(TripChallan challan);

    List<TripChallanResponse> toChallans(List<TripChallan> challans);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    TripPickLineResponse toPick(PickLine line);

    @Mapping(target = "freeQty", source = "freeQty", qualifiedByName = "plain")
    @Mapping(target = "value", source = "value", qualifiedByName = "amount")
    SchemeGivenResponse toGiven(Given given);

    @Mapping(target = "claimed", source = "claimed", qualifiedByName = "amount")
    @Mapping(target = "received", source = "received", qualifiedByName = "amount")
    @Mapping(target = "difference", source = "difference", qualifiedByName = "amount")
    SchemeClaimResponse toClaim(SchemeClaim claim);
}
