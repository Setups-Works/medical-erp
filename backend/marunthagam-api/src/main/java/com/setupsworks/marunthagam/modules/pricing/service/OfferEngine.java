package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.pricing.api.CustomerSegments;
import com.setupsworks.marunthagam.modules.pricing.api.Offers;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Offer;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferUse;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferUseRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferUseRepository.Uses;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingNameRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingNameRepository.Belonging;
import com.setupsworks.marunthagam.modules.pricing.repository.SavedOfferRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.SavedOfferRepository.UseLimit;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link Offers}: which saved offers a bill may have, then the arithmetic of {@link OfferRules}. */
@Service
class OfferEngine implements Offers {

    private final SavedOfferRepository offers;
    private final OfferUseRepository uses;
    private final PricingNameRepository names;
    private final OfferReader reader;
    private final CustomerSegments segments;
    private final Clock clock;

    OfferEngine(SavedOfferRepository offers, OfferUseRepository uses, PricingNameRepository names, OfferReader reader,
            CustomerSegments segments, Clock clock) {
        this.offers = offers;
        this.uses = uses;
        this.names = names;
        this.reader = reader;
        this.segments = segments;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Outcome evaluate(Ask ask) {
        String code = ask.couponCode() == null || ask.couponCode().isBlank() ? null : ask.couponCode().strip().toUpperCase(Locale.ROOT);
        LocalDate day = ask.at().toLocalDate();
        List<Offer> running = reader.withTargets(ask.tenantId(), offers.findRunning(ask.tenantId(), ask.branchId(), day)).stream()
                .map(OfferReader.Saved::offer).filter(o -> o.couponCode() == null || o.couponCode().equals(code)).toList();
        if (running.isEmpty() && code == null) {
            return new Outcome(ask.lines().stream().map(l -> BigDecimal.ZERO).toList(), List.of(), null);
        }
        List<UUID> ids = running.stream().map(Offer::id).toList();
        Map<UUID, Long> used = ask.checkLimits() ? used(ask.tenantId(), ids, null) : Map.of();
        Map<UUID, Long> mine = ask.checkLimits() && ask.partyId() != null ? used(ask.tenantId(), ids, ask.partyId()) : Map.of();
        List<Offer> allowed = new ArrayList<>();
        String problem = null;
        for (Offer o : running) {
            String why = refusal(o, ask, used.getOrDefault(o.id(), 0L), mine.getOrDefault(o.id(), 0L));
            if (why == null) {
                allowed.add(o);
            } else if (o.couponCode() != null) {
                problem = why;
            }
        }
        List<UUID> itemIds = ask.lines().stream().map(Line::itemId).distinct().toList();
        Map<UUID, Belonging> belongs = itemIds.isEmpty() ? Map.of() : names.belongings(ask.tenantId(), itemIds).stream()
                .collect(Collectors.toMap(Belonging::getId, b -> b));
        List<OfferRules.Line> lines = ask.lines().stream().map(l -> {
            Belonging b = belongs.get(l.itemId());
            return new OfferRules.Line(l.itemId(), groups(b), b == null ? null : b.getManufacturer(), l.packs(), l.wholePacks(), l.value(), l.expiryDate(), l.typedDiscount());
        }).toList();
        OfferRules.Result r = OfferRules.apply(allowed, lines, day);
        List<Applied> applied = r.used().stream().map(u -> new Applied(u.offer().id(), u.offer().name(), u.offer().couponCode(), u.discount())).toList();
        if (code != null && problem == null && applied.stream().noneMatch(a -> code.equals(a.couponCode()))) {
            problem = allowed.stream().filter(o -> code.equals(o.couponCode())).findFirst().map(o -> notEarned(o, ask, applied))
                    .orElseGet(() -> notRunning(ask, code, day));
        }
        return new Outcome(r.lineDiscounts(), applied, problem);
    }

    private String refusal(Offer o, Ask ask, long used, long mine) {
        if (!OfferRules.runsAt(o, ask.at())) {
            return "This code can't be used at this time of day or on this weekday.";
        }
        boolean needsCustomer = o.segmentId() != null || o.spendDays() != null || o.maxUsesPerCustomer() != null;
        if (needsCustomer && ask.partyId() == null) {
            return "Choose the customer first: this code is only for known customers.";
        }
        if (o.maxUses() != null && used >= o.maxUses()) {
            return "This code has been used as often as it can be.";
        }
        if (o.maxUsesPerCustomer() != null && mine >= o.maxUsesPerCustomer()) {
            return "This customer has already used this code.";
        }
        if (o.segmentId() != null && !segments.contains(ask.tenantId(), o.segmentId(), ask.partyId(), ask.at().toLocalDate())) {
            return "This code isn't for this customer.";
        }
        if (o.spendDays() != null && ask.spentSince().apply(ask.at().toLocalDate().minusDays(o.spendDays())).compareTo(o.spendMin()) < 0) {
            return "This customer hasn't bought enough yet for this code.";
        }
        return null;
    }

    private static String notEarned(Offer o, Ask ask, List<Applied> applied) {
        BigDecimal value = ask.lines().stream().map(Line::value).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (o.minBill() != null && value.compareTo(o.minBill()) < 0) {
            return "The medicines on this bill must come to at least ₹" + o.minBill().stripTrailingZeros().toPlainString() + " for this code.";
        }
        return applied.isEmpty() ? "Nothing on this bill gets this offer." : "This code can't be combined with the offer already on this bill, or nothing on the bill gets it.";
    }

    private String notRunning(Ask ask, String code, LocalDate day) {
        return offers.findByCode(ask.tenantId(), code, Limit.of(1)).stream().findFirst()
                .map(o -> o.offer(List.of())).map(o -> switch (OfferRules.state(o.active(), o.validFrom(), o.validTo(), day)) {
            case OFF -> "This code is switched off.";
            case UPCOMING -> "This code can't be used yet.";
            case ENDED -> "This code has ended.";
            case CURRENT -> "This code is for another branch.";
        }).orElse("There is no offer with this code.");
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Ask ask, UUID invoiceId, LocalDate on, BigDecimal billTotal, List<Applied> applied) {
        if (applied.isEmpty()) {
            return;
        }
        List<UUID> ids = applied.stream().map(Applied::offerId).toList();
        if (ask.checkLimits()) {
            offers.lock(ask.tenantId(), ids);
            Map<UUID, Long> used = used(ask.tenantId(), ids, null);
            Map<UUID, Long> mine = ask.partyId() == null ? Map.of() : used(ask.tenantId(), ids, ask.partyId());
            for (UseLimit o : offers.findLimits(ask.tenantId(), ids)) {
                if (o.getMaxUses() != null && used.getOrDefault(o.getId(), 0L) >= o.getMaxUses()
                        || o.getMaxUsesPerCustomer() != null && mine.getOrDefault(o.getId(), 0L) >= o.getMaxUsesPerCustomer()) {
                    throw new MarunthagamException(ErrorKind.CONFLICT, "PRICING_OFFER_USED_UP", "The offer \"" + o.getName() + "\" was just used for the last time. Check the new total.");
                }
            }
        }
        // Written at once: the sale goes on with its own SQL in this transaction.
        OfferUse.Bill bill = new OfferUse.Bill(ask.tenantId(), ask.branchId(), invoiceId, ask.partyId(), on, billTotal);
        uses.saveAllAndFlush(applied.stream().map(a -> new OfferUse(bill, a.offerId(), a.name(), a.discount(),
                TenantContext.userId().orElse(null), clock.instant())).toList());
    }

    /** On how many bills each offer was used, by this customer or by anyone; offers never used are left out. */
    private Map<UUID, Long> used(UUID tenantId, List<UUID> offerIds, UUID partyId) {
        if (offerIds.isEmpty()) {
            return Map.of();
        }
        return (partyId == null ? uses.countUses(tenantId, offerIds) : uses.countUses(tenantId, offerIds, partyId)).stream()
                .collect(Collectors.toMap(Uses::getOfferId, Uses::getBills));
    }

    /** The medicine's category and that category's parent. */
    private static Set<UUID> groups(Belonging b) {
        return b == null ? Set.of()
                : Stream.of(b.getCategory(), b.getParent()).filter(Objects::nonNull).collect(Collectors.toSet());
    }
}
