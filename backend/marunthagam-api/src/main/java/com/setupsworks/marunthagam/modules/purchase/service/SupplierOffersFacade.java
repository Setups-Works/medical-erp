package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.api.SupplierOffers.Offer;
import com.setupsworks.marunthagam.modules.purchase.api.SupplierOffers;
import com.setupsworks.marunthagam.modules.purchase.domain.OfferTerms;
import com.setupsworks.marunthagam.modules.purchase.domain.RateContract;
import com.setupsworks.marunthagam.modules.purchase.repository.RateContractRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferRepository.OfferRow;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SupplierOffers}: valid price list lines with the rate contract laid over them ({@link OfferTerms}). */
@Service
@Transactional(readOnly = true)
class SupplierOffersFacade implements SupplierOffers {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private record Pair(UUID supplierId, UUID itemId) {
    }

    private final SupplierOfferRepository offers;
    private final RateContractRepository contracts;
    private final SupplierLookup suppliers;
    private final Clock clock;

    SupplierOffersFacade(SupplierOfferRepository offers, RateContractRepository contracts, SupplierLookup suppliers, Clock clock) {
        this.offers = offers;
        this.contracts = contracts;
        this.suppliers = suppliers;
        this.clock = clock;
    }

    @Override
    public List<Offer> search(UUID tenantId, String text, Collection<UUID> itemIds, int limit) {
        List<OfferRow> found = new ArrayList<>(offers.search(tenantId, SearchText.contains(text),
                text.toLowerCase(Locale.ROOT), today(), limit));
        Set<UUID> seen = found.stream().map(OfferRow::getId).collect(Collectors.toSet());
        listed(tenantId, itemIds).stream().filter(r -> seen.add(r.getId())).forEach(found::add);
        List<Offer> out = new ArrayList<>(priced(tenantId, found));
        out.addAll(contracts(tenantId, itemIds));
        return out;
    }

    @Override
    public List<Offer> find(UUID tenantId, Collection<UUID> offerIds) {
        return offerIds.isEmpty() ? List.of() : priced(tenantId, offers.findLive(tenantId, offerIds, today()));
    }

    private List<OfferRow> listed(UUID tenantId, Collection<UUID> itemIds) {
        return itemIds.isEmpty() ? List.of() : offers.findLiveOfItems(tenantId, itemIds, today());
    }

    @Override
    public List<Offer> contracts(UUID tenantId, Collection<UUID> itemIds) {
        List<RateContract> agreed = agreed(tenantId, itemIds).values().stream().filter(c -> c.getAgreedRate() != null).toList();
        if (agreed.isEmpty()) {
            return List.of();
        }
        Set<Pair> onList = new HashSet<>();
        listed(tenantId, itemIds).forEach(r -> onList.add(new Pair(r.getSupplierId(), r.getItemId())));
        Map<UUID, String> names = suppliers.names(tenantId, agreed.stream().map(RateContract::getSupplierId).distinct().toList());
        return agreed.stream().filter(c -> !onList.contains(new Pair(c.getSupplierId(), c.getItem().getId())))
                .map(c -> new Offer(null, c.getSupplierId(), names.get(c.getSupplierId()), c.getItem().getId(), c.getItem().getCode(), c.getItem().getName(),
                        null, null, c.getAgreedRate(), c.getDiscountPct(), true, c.getSchemeBuy(), c.getSchemeFree(), null, c.getValidFrom()))
                .toList();
    }

    private List<Offer> priced(UUID tenantId, List<OfferRow> rows) {
        Map<Pair, RateContract> agreed = agreed(tenantId, rows.stream().map(OfferRow::getItemId).filter(Objects::nonNull).distinct().toList());
        return rows.stream().map(l -> {
            RateContract c = l.getItemId() == null ? null : agreed.get(new Pair(l.getSupplierId(), l.getItemId()));
            OfferTerms t = OfferTerms.of(new OfferTerms(l.getRate(), l.getDiscountPct(), l.getSchemeBuy(), l.getSchemeFree(), false),
                    c == null ? null : new OfferTerms(c.getAgreedRate(), c.getDiscountPct(), c.getSchemeBuy(), c.getSchemeFree(), true));
            return new Offer(l.getId(), l.getSupplierId(), l.getSupplierName(), l.getItemId(), l.getCode(), l.getName(), l.getPackLabel(),
                    l.getManufacturer(), t.rate(), t.discountPct(), t.contract(), t.schemeBuy(), t.schemeFree(), l.getStockQty(), l.getAsOf());
        }).toList();
    }

    /** One contract per supplier and medicine: two never cover the same day. */
    private Map<Pair, RateContract> agreed(UUID tenantId, Collection<UUID> itemIds) {
        Map<Pair, RateContract> out = new HashMap<>();
        if (itemIds.isEmpty()) {
            return out;
        }
        contracts.findValidWithAnyone(tenantId, itemIds, today()).forEach(c -> out.putIfAbsent(new Pair(c.getSupplierId(), c.getItem().getId()), c));
        return out;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }
}
