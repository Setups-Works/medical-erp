package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.modules.pricing.api.SaleSchemes;
import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyRules;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeState;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeUse;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeKind;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules;
import com.setupsworks.marunthagam.modules.pricing.repository.FreeQtySchemeStore;
import com.setupsworks.marunthagam.modules.pricing.repository.TradeSchemeStore;

/** {@link SaleSchemes} over the saved schemes, with the same precedence as the scheme screens. */
@Service
class SaleSchemeReader implements SaleSchemes {

    private static final UUID NONE = new UUID(0, 0);

    private final FreeQtySchemeStore freeStore;
    private final TradeSchemeStore tradeStore;

    SaleSchemeReader(FreeQtySchemeStore freeStore, TradeSchemeStore tradeStore) {
        this.freeStore = freeStore;
        this.tradeStore = tradeStore;
    }

    @Override
    @Transactional(readOnly = true)
    public Schemes of(UUID tenantId, UUID partyId, Collection<UUID> itemIds, LocalDate day) {
        List<UUID> ids = itemIds.stream().distinct().toList();
        Map<UUID, FreeSlab> free = new HashMap<>();
        for (UUID id : ids) {
            // Active schemes of one medicine never overlap for the same use, so at most one is current.
            freeStore.activeOfItem(tenantId, id, NONE).stream().filter(r -> r.appliesTo() != SchemeUse.PURCHASE
                    && FreeQtyRules.state(r.active(), r.validFrom(), r.validTo(), day) == SchemeState.CURRENT)
                    .findFirst().ifPresent(r -> free.put(id, new FreeSlab(r.buyQty(), r.freeQty())));
        }
        List<TradeSchemeRules.Scheme> schemes = tradeStore.allActive(tenantId, null).stream()
                .map(TradeSchemeService::scheme).toList();
        Map<UUID, ItemDiscount> discounts = new HashMap<>();
        TradeSchemeRules.evaluate(schemes, partyId, day,
                ids.stream().map(i -> new TradeSchemeRules.Line(i, BigDecimal.ZERO)).toList()).lines().stream()
                .filter(p -> p.scheme() != null)
                .forEach(p -> discounts.put(ids.get(p.index()), new ItemDiscount(p.scheme().name(), p.scheme().discountPct())));
        List<String> offers = schemes.stream().filter(s -> s.kind() != TradeSchemeKind.ITEM_PERCENT
                && TradeSchemeRules.eligible(s, partyId, day)).map(SaleSchemeReader::words).toList();
        return new Schemes(free, discounts, offers);
    }

    private static String words(TradeSchemeRules.Scheme s) {
        String from = " on ₹" + s.minSpend().stripTrailingZeros().toPlainString() + " or more";
        return s.name() + ": " + (s.kind() == TradeSchemeKind.VALUE_PERCENT
                ? s.discountPct().stripTrailingZeros().toPlainString() + "% off" + from
                : "free goods" + from);
    }
}
