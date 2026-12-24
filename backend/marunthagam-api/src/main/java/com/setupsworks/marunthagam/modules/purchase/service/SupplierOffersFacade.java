package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.api.SupplierOffers;
import com.setupsworks.marunthagam.modules.purchase.domain.OfferTerms;
import com.setupsworks.marunthagam.modules.purchase.repository.RateContractStore;
import com.setupsworks.marunthagam.modules.purchase.repository.RateContractStore.Contract;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferStore;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferStore.Line;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferStore.LineRow;

/** {@link SupplierOffers}: valid price list lines with the rate contract laid over them ({@link OfferTerms}). */
@Service
@Transactional(readOnly = true)
class SupplierOffersFacade implements SupplierOffers {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private record Pair(UUID supplierId, UUID itemId) {
    }

    private final SupplierOfferStore store;
    private final RateContractStore contracts;
    private final SupplierLookup suppliers;
    private final Clock clock;

    SupplierOffersFacade(SupplierOfferStore store, RateContractStore contracts, SupplierLookup suppliers, Clock clock) {
        this.store = store;
        this.contracts = contracts;
        this.suppliers = suppliers;
        this.clock = clock;
    }

    @Override
    public List<Offer> search(UUID tenantId, String text, Collection<UUID> itemIds, int limit) {
        List<Offer> out = new ArrayList<>(priced(tenantId, store.search(tenantId, text, itemIds, today(), limit)));
        out.addAll(contracts(tenantId, itemIds));
        return out;
    }

    @Override
    public List<Offer> find(UUID tenantId, Collection<UUID> offerIds) {
        return priced(tenantId, store.live(tenantId, offerIds, today()));
    }

    @Override
    public List<Offer> contracts(UUID tenantId, Collection<UUID> itemIds) {
        List<Contract> agreed = agreed(tenantId, itemIds).values().stream().filter(c -> c.agreedRate() != null).toList();
        if (agreed.isEmpty()) {
            return List.of();
        }
        Set<Pair> listed = new HashSet<>();
        store.listed(tenantId, itemIds, today()).forEach(r -> listed.add(new Pair(r.supplierId(), r.line().itemId())));
        Map<UUID, String> names = suppliers.names(tenantId, agreed.stream().map(Contract::supplierId).distinct().toList());
        return agreed.stream().filter(c -> !listed.contains(new Pair(c.supplierId(), c.itemId())))
                .map(c -> new Offer(null, c.supplierId(), names.get(c.supplierId()), c.itemId(), c.itemCode(), c.itemName(),
                        null, null, c.agreedRate(), c.discountPct(), true, c.schemeBuy(), c.schemeFree(), null, c.validFrom()))
                .toList();
    }

    private List<Offer> priced(UUID tenantId, List<LineRow> rows) {
        Map<Pair, Contract> agreed = agreed(tenantId, rows.stream().map(r -> r.line().itemId()).filter(Objects::nonNull).distinct().toList());
        return rows.stream().map(r -> {
            Line l = r.line();
            Contract c = l.itemId() == null ? null : agreed.get(new Pair(r.supplierId(), l.itemId()));
            OfferTerms t = OfferTerms.of(new OfferTerms(l.rate(), l.discountPct(), l.schemeBuy(), l.schemeFree(), false),
                    c == null ? null : new OfferTerms(c.agreedRate(), c.discountPct(), c.schemeBuy(), c.schemeFree(), true));
            return new Offer(l.id(), r.supplierId(), r.supplierName(), l.itemId(), l.code(), l.name(), l.packLabel(),
                    l.manufacturer(), t.rate(), t.discountPct(), t.contract(), t.schemeBuy(), t.schemeFree(), l.stockQty(), r.asOf());
        }).toList();
    }

    /** One contract per supplier and medicine: two never cover the same day. */
    private Map<Pair, Contract> agreed(UUID tenantId, Collection<UUID> itemIds) {
        Map<Pair, Contract> out = new HashMap<>();
        contracts.validForItems(tenantId, itemIds, today()).forEach(c -> out.putIfAbsent(new Pair(c.supplierId(), c.itemId()), c));
        return out;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }
}
