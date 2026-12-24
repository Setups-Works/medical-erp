package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.pricing.api.CustomerSegments;
import com.setupsworks.marunthagam.modules.pricing.api.Offers;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Offer;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferStore;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferStore.Belongs;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferStore.Uses;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link Offers}: which saved offers a bill may have, then the arithmetic of {@link OfferRules}. */
@Service
class OfferEngine implements Offers {

    private static final Belongs NOWHERE = new Belongs(Set.of(), null);

    private final OfferStore store;
    private final CustomerSegments segments;
    private final Clock clock;

    OfferEngine(OfferStore store, CustomerSegments segments, Clock clock) {
        this.store = store;
        this.segments = segments;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Outcome evaluate(Ask ask) {
        String code = ask.couponCode() == null || ask.couponCode().isBlank() ? null : ask.couponCode().strip().toUpperCase(Locale.ROOT);
        LocalDate day = ask.at().toLocalDate();
        List<Offer> running = store.running(ask.tenantId(), ask.branchId(), day).stream().filter(o -> o.couponCode() == null || o.couponCode().equals(code)).toList();
        if (running.isEmpty() && code == null) {
            return new Outcome(ask.lines().stream().map(l -> BigDecimal.ZERO).toList(), List.of(), null);
        }
        List<UUID> ids = running.stream().map(Offer::id).toList();
        Map<UUID, Uses> uses = ask.checkLimits() ? store.uses(ask.tenantId(), ids, null) : Map.of();
        Map<UUID, Uses> mine = ask.checkLimits() && ask.partyId() != null ? store.uses(ask.tenantId(), ids, ask.partyId()) : Map.of();
        List<Offer> allowed = new ArrayList<>();
        String problem = null;
        for (Offer o : running) {
            String why = refusal(o, ask, uses.get(o.id()), mine.get(o.id()));
            if (why == null) {
                allowed.add(o);
            } else if (o.couponCode() != null) {
                problem = why;
            }
        }
        Map<UUID, Belongs> belongs = store.belongs(ask.tenantId(), ask.lines().stream().map(Line::itemId).distinct().toList());
        List<OfferRules.Line> lines = ask.lines().stream().map(l -> {
            Belongs b = belongs.getOrDefault(l.itemId(), NOWHERE);
            return new OfferRules.Line(l.itemId(), b.groups(), b.manufacturerId(), l.packs(), l.wholePacks(), l.value(), l.expiryDate(), l.typedDiscount());
        }).toList();
        OfferRules.Result r = OfferRules.apply(allowed, lines, day);
        List<Applied> applied = r.used().stream().map(u -> new Applied(u.offer().id(), u.offer().name(), u.offer().couponCode(), u.discount())).toList();
        if (code != null && problem == null && applied.stream().noneMatch(a -> code.equals(a.couponCode()))) {
            problem = allowed.stream().filter(o -> code.equals(o.couponCode())).findFirst().map(o -> notEarned(o, ask, applied))
                    .orElseGet(() -> notRunning(ask, code, day));
        }
        return new Outcome(r.lineDiscounts(), applied, problem);
    }

    private String refusal(Offer o, Ask ask, Uses uses, Uses mine) {
        if (!OfferRules.runsAt(o, ask.at())) {
            return "This code can't be used at this time of day or on this weekday.";
        }
        boolean needsCustomer = o.segmentId() != null || o.spendDays() != null || o.maxUsesPerCustomer() != null;
        if (needsCustomer && ask.partyId() == null) {
            return "Choose the customer first: this code is only for known customers.";
        }
        if (o.maxUses() != null && uses != null && uses.bills() >= o.maxUses()) {
            return "This code has been used as often as it can be.";
        }
        if (o.maxUsesPerCustomer() != null && mine != null && mine.bills() >= o.maxUsesPerCustomer()) {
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
        return store.byCode(ask.tenantId(), code).map(o -> switch (OfferRules.state(o.active(), o.validFrom(), o.validTo(), day)) {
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
            store.lock(ask.tenantId(), ids);
            Map<UUID, Uses> uses = store.uses(ask.tenantId(), ids, null);
            Map<UUID, Uses> mine = ask.partyId() == null ? Map.of() : store.uses(ask.tenantId(), ids, ask.partyId());
            for (UUID id : ids) {
                Offer o = store.find(ask.tenantId(), id).orElseThrow().offer();
                if (o.maxUses() != null && uses.containsKey(id) && uses.get(id).bills() >= o.maxUses()
                        || o.maxUsesPerCustomer() != null && mine.containsKey(id) && mine.get(id).bills() >= o.maxUsesPerCustomer()) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "PRICING_OFFER_USED_UP", "The offer \"" + o.name() + "\" was just used for the last time. Check the new total.");
                }
            }
        }
        for (Applied a : applied) {
            store.insertUse(ask.tenantId(), ask.branchId(), a.offerId(), invoiceId, ask.partyId(), on, a.name(), a.discount(), billTotal, TenantContext.userId().orElse(null), clock.instant());
        }
    }
}
