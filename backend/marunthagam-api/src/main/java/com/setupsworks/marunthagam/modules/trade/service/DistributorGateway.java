package com.setupsworks.marunthagam.modules.trade.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.catalog.api.ItemMatching;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering.Ask;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering.Quote;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.modules.trade.repository.TradeConnectionStore;
import com.setupsworks.marunthagam.modules.trade.repository.TradeConnectionStore.Row;
import com.setupsworks.marunthagam.security.TenantContext;

/**
 * The one door to the other business. Work runs as the distributor's tenant with no person, only for an active link of
 * the signed-in retailer, and only for what that customer may see: its own rate, discount and free goods, and stock as
 * the distributor chose to show it. Never call it inside a transaction: RLS takes the tenant when a connection is opened.
 */
@Component
class DistributorGateway {

    private static final Logger LOG = LoggerFactory.getLogger(DistributorGateway.class);
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final TradeConnectionStore connections;
    private final TenantFacade tenants;
    private final BillingItems items;
    private final ItemMatching matching;
    private final TaxRateDirectory taxes;
    private final RetailerOrdering ordering;
    private final Clock clock;

    DistributorGateway(TradeConnectionStore connections, TenantFacade tenants, BillingItems items, ItemMatching matching,
            TaxRateDirectory taxes, RetailerOrdering ordering, Clock clock) {
        this.connections = connections;
        this.tenants = tenants;
        this.items = items;
        this.matching = matching;
        this.taxes = taxes;
        this.ordering = ordering;
        this.clock = clock;
    }

    /** A distributor's medicine as this retailer gets it. {@code stockQty} null: the distributor shows only whether there is any. */
    record Offer(UUID id, String code, ItemMatching.Foreign item, BigDecimal gstRate, Quote price, BigDecimal stockQty,
            boolean inStock) {
    }

    record Offers(List<Offer> lines, List<String> schemes) {
    }

    /** The link as the signed-in retailer, live or not at all. */
    Row link(UUID connectionId) {
        UUID me = TenantContext.requireTenantId();
        Row row = connections.find(me, connectionId, false).filter(r -> me.equals(r.retailerId()))
                .orElseThrow(TradeConnectionService::notFound);
        if (!row.active()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TRADE_LINK_ENDED",
                    "Online ordering with " + row.distributorName() + " has ended.");
        }
        return row;
    }

    Offers search(Row link, String text, int limit) {
        return read(link, () -> offers(link, items.search(link.distributorId(), text, limit).stream()
                .filter(i -> !i.discontinued()).toList(), Map.of()));
    }

    /** In the order asked; a medicine that isn't the distributor's (or is gone) is left out. */
    Offers price(Row link, Map<UUID, BigDecimal> qtyByItem) {
        return read(link, () -> {
            Map<UUID, BillingItems.Item> found = items.find(link.distributorId(), qtyByItem.keySet()).stream()
                    .filter(i -> !i.discontinued()).collect(Collectors.toMap(BillingItems.Item::id, Function.identity()));
            return offers(link, qtyByItem.keySet().stream().map(found::get).filter(java.util.Objects::nonNull).toList(), qtyByItem);
        });
    }

    /** Runs {@code work} as the distributor. */
    <T> T as(Row link, Supplier<T> work) {
        return OtherBusiness.call(link.distributorId(), work);
    }

    static MarunthagamException notReady(String distributor) {
        return new MarunthagamException(HttpStatus.CONFLICT, "TRADE_DISTRIBUTOR_NOT_READY",
                distributor + " can't take online orders just now. Try again later or call them.");
    }

    boolean open(Row link) {
        return as(link, () -> tenants.isActive(link.distributorId()));
    }

    /** What went wrong inside the other business is logged, never told: the retailer only learns that it isn't ready. */
    private <T> T read(Row link, Supplier<T> work) {
        if (!open(link)) {
            throw notReady(link.distributorName());
        }
        try {
            return as(link, work);
        } catch (MarunthagamException e) {
            LOG.warn("Reading distributor data for link {} failed: {}", link.id(), e.code());
            throw notReady(link.distributorName());
        }
    }

    private Offers offers(Row link, List<BillingItems.Item> found, Map<UUID, BigDecimal> qtyByItem) {
        if (found.isEmpty()) {
            return new Offers(List.of(), List.of());
        }
        RetailerOrdering.Quotes quotes = ordering.quote(link.branchId(), link.customerId(),
                found.stream().map(i -> new Ask(i.id(), qtyByItem.get(i.id()))).toList());
        Map<UUID, Quote> prices = quotes.lines().stream().collect(Collectors.toMap(Quote::itemId, Function.identity()));
        Map<UUID, List<String>> barcodes = matching.barcodes(link.distributorId(), found.stream().map(BillingItems.Item::id).toList());
        Map<String, Optional<BigDecimal>> gst = gstRates(found.stream().map(BillingItems.Item::hsnCode).toList());
        return new Offers(found.stream().map(i -> {
            Quote q = prices.get(i.id());
            return new Offer(i.id(), i.code(), new ItemMatching.Foreign(i.name(), i.genericName(), i.composition(),
                    i.manufacturerName(), i.packLabel(), i.hsnCode(), barcodes.getOrDefault(i.id(), List.of())),
                    gst.getOrDefault(i.hsnCode(), Optional.empty()).orElse(null), q,
                    link.showStockQty() ? q.available() : null, q.available().signum() > 0);
        }).toList(), quotes.offers());
    }

    /** The GST in force today for each HSN, from the tax master of the business in context. */
    Map<String, Optional<BigDecimal>> gstRates(Collection<String> hsnCodes) {
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        Map<String, Optional<BigDecimal>> out = new HashMap<>();
        for (String hsn : hsnCodes) {
            if (hsn != null && !out.containsKey(hsn)) {
                out.put(hsn, taxes.forHsn(hsn, today).map(TaxRateDirectory.Rate::rate));
            }
        }
        return out;
    }
}
