package com.setupsworks.marunthagam.modules.pricing.mapper;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules;
import com.setupsworks.marunthagam.modules.pricing.dto.response.OfferResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.OfferUsageResponse;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferUseRepository.UsageLine;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/** Copies fields only: names, uses, state and summary are worked out by the service. */
@Mapper(uses = TwoDecimals.class)
public interface OfferMapper {

    @Mapping(target = "targets", source = "named")
    @Mapping(target = "value", source = "offer.value", qualifiedByName = "plain")
    OfferResponse toResponse(OfferRules.Offer offer, List<OfferResponse.Target> named, String branchName,
            String segmentName, String state, long uses, String discountGiven, String summary, boolean canEdit,
            long version);

    OfferResponse.Target toTarget(OfferRules.Target target, String type, UUID id, String name);

    OfferUsageResponse.Line toLine(UsageLine line);

    /** Without trailing zeros: "10", "7.5". */
    @Named("plain")
    default String plain(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }

    /** Bit 0 = Monday, answered as 1 to 7. */
    default List<Integer> days(int bits) {
        return IntStream.rangeClosed(1, 7).filter(d -> (bits >> (d - 1) & 1) == 1).boxed().toList();
    }

    /** "14:30". */
    default String time(LocalTime t) {
        return t == null ? null : t.toString();
    }
}
