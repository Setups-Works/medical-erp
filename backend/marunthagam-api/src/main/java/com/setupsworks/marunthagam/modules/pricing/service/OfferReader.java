package com.setupsworks.marunthagam.modules.pricing.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Offer;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Target;
import com.setupsworks.marunthagam.modules.pricing.domain.SavedOffer;
import com.setupsworks.marunthagam.modules.pricing.domain.SavedOfferTarget;
import com.setupsworks.marunthagam.modules.pricing.repository.SavedOfferTargetRepository;

import org.springframework.stereotype.Component;

/** Saved offers with what they are for, the way {@link OfferRules} and the screens need them. */
@Component
class OfferReader {

    record Saved(Offer offer, long version) {
    }

    private final SavedOfferTargetRepository targets;

    OfferReader(SavedOfferTargetRepository targets) {
        this.targets = targets;
    }

    /** In the same order. */
    List<Saved> withTargets(UUID tenantId, List<SavedOffer> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<Target>> byOffer = targets.findOfOffers(tenantId, found.stream().map(SavedOffer::getId).toList())
                .stream().collect(Collectors.groupingBy(SavedOfferTarget::getOfferId,
                        Collectors.mapping(SavedOfferTarget::target, Collectors.toList())));
        return found.stream().map(o -> new Saved(o.offer(byOffer.getOrDefault(o.getId(), List.of())), o.getVersion()))
                .toList();
    }

    Saved withTargets(UUID tenantId, SavedOffer offer) {
        return withTargets(tenantId, List.of(offer)).getFirst();
    }
}
