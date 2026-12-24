package com.setupsworks.marunthagam.modules.trade.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.ItemMatching;
import com.setupsworks.marunthagam.modules.trade.domain.TradeMaths;
import com.setupsworks.marunthagam.modules.trade.repository.TradeConnectionStore.Row;
import com.setupsworks.marunthagam.modules.trade.repository.TradeItemMapStore;
import com.setupsworks.marunthagam.modules.trade.service.DistributorGateway.Offer;
import com.setupsworks.marunthagam.modules.trade.service.DistributorGateway.Offers;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A linked distributor's medicines with this retailer's live rate, schemes and stock, and which of the retailer's own
 * medicines each one is. A match is found by barcode, then by name, pack and manufacturer; otherwise a person chooses.
 */
@Service
public class TradeCatalogueService {

    static final int MIN_SEARCH = 2;

    private final DistributorGateway gateway;
    private final TradeItemMapStore maps;
    private final ItemMatching matching;
    private final BillingItems items;
    private final CatalogFacade catalog;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TradeProperties properties;
    private final TransactionTemplate tx;
    private final Clock clock;

    TradeCatalogueService(DistributorGateway gateway, TradeItemMapStore maps, ItemMatching matching, BillingItems items,
            CatalogFacade catalog, PermissionChecker permissions, AuditRecorder audit, TradeProperties properties,
            PlatformTransactionManager transactions, Clock clock) {
        this.gateway = gateway;
        this.maps = maps;
        this.matching = matching;
        this.items = items;
        this.catalog = catalog;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    @Schema(name = "TradeItemMatch", description = "The retailer's own medicine. matchedBy: BARCODE, NAME, PERSON, ADDED. "
            + "hsnDiffers / gstDiffers: the two businesses have different codes or rates; the retailer's own are used in its books")
    public record Match(UUID itemId, String name, String matchedBy, String hsnCode, String gstRate, boolean hsnDiffers,
            boolean gstDiffers) {
    }

    @Schema(name = "TradeCatalogueItem", description = "rate null: not on the retailer's price list, so it can't be ordered online. "
            + "stockQty null: the distributor shows only inStock. Money before GST as decimal text")
    public record CatalogueItem(UUID distributorItemId, String code, String name, String genericName, String manufacturer,
            String packLabel, String hsnCode, String gstRate, String rate, String discountPct, String discountName,
            String netRate, String freeScheme, String stockQty, boolean inStock, Match match) {
    }

    @Schema(name = "TradeCatalogue")
    public record Catalogue(List<CatalogueItem> items, List<String> offers) {
    }

    public Catalogue search(UUID connectionId, String text) {
        permissions.require(TradeOrderService.MANAGE);
        String q = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (q.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        Row link = gateway.link(connectionId);
        Offers offers = gateway.search(link, q, properties.searchLimit());
        Map<UUID, Match> matches = matches(link, offers.lines());
        return new Catalogue(offers.lines().stream().map(o -> view(o, matches.get(o.id()))).toList(), offers.schemes());
    }

    /** Says which own medicine it is ({@code itemId}), or adds it as a new one ({@code itemId} null). */
    public CatalogueItem match(UUID connectionId, UUID distributorItemId, UUID itemId) {
        permissions.require(TradeOrderService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row link = gateway.link(connectionId);
        Map<UUID, BigDecimal> one = new HashMap<>();
        one.put(distributorItemId, null);
        Offer offer = gateway.price(link, one).lines().stream().findFirst().orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "TRADE_ITEM_NOT_FOUND", "The distributor no longer sells this medicine."));
        if (itemId != null && catalog.findItem(itemId).filter(i -> i.active() && !i.discontinued()).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "TRADE_OWN_ITEM_NOT_FOUND",
                    "Choose one of your active medicines.").setProperty("field", "itemId");
        }
        tx.executeWithoutResult(s -> {
            UUID own = itemId != null ? itemId : matching.add(offer.item());
            String by = itemId != null ? "PERSON" : "ADDED";
            maps.save(tenantId, link.id(), offer.id(), own, by, TenantContext.userId().orElse(null), clock.instant());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TRADE_ITEM_MATCH, offer.id(),
                    "Matched " + offer.item().name() + " of " + link.distributorName())
                    .after(Map.of("itemId", own.toString(), "matchedBy", by)));
        });
        return view(offer, matches(link, List.of(offer)).get(offer.id()));
    }

    /** The own medicine of each offer, saved or found now. Reads only: a found match is saved when it is ordered. */
    Map<UUID, Match> matches(Row link, List<Offer> offers) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, TradeItemMapStore.Saved> known = new HashMap<>(maps.find(tenantId, link.id(), offers.stream().map(Offer::id).toList()));
        for (Offer o : offers) {
            if (!known.containsKey(o.id())) {
                matching.match(tenantId, o.item()).ifPresent(m -> known.put(o.id(), new TradeItemMapStore.Saved(m.itemId(), m.by())));
            }
        }
        Map<UUID, BillingItems.Item> own = items.find(tenantId, known.values().stream().map(TradeItemMapStore.Saved::itemId)
                .distinct().toList()).stream().collect(Collectors.toMap(BillingItems.Item::id, Function.identity()));
        Map<String, Optional<BigDecimal>> gst = gateway.gstRates(own.values().stream().map(BillingItems.Item::hsnCode).toList());
        Map<UUID, Match> out = new HashMap<>();
        for (Offer o : offers) {
            TradeItemMapStore.Saved s = known.get(o.id());
            BillingItems.Item mine = s == null ? null : own.get(s.itemId());
            if (mine == null || mine.discontinued()) {
                continue;
            }
            BigDecimal rate = gst.getOrDefault(mine.hsnCode(), Optional.empty()).orElse(null);
            out.put(o.id(), new Match(mine.id(), mine.name(), s.by(), mine.hsnCode(), TradeMaths.plain(rate),
                    !Objects.equals(mine.hsnCode(), o.item().hsnCode()), differs(rate, o.gstRate())));
        }
        return out;
    }

    static CatalogueItem view(Offer o, Match match) {
        BigDecimal rate = o.price().rate();
        BigDecimal pct = o.price().discountPct();
        return new CatalogueItem(o.id(), o.code(), o.item().name(), o.item().genericName(), o.item().manufacturerName(),
                o.item().packLabel(), o.item().hsnCode(), TradeMaths.plain(o.gstRate()), TradeMaths.money(rate),
                TradeMaths.plain(pct), o.price().discountName(), rate == null ? null : TradeMaths.money(TradeMaths.netRate(rate, pct)),
                o.price().freeScheme(), TradeMaths.plain(o.stockQty()), o.inStock(), match);
    }

    private static boolean differs(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? a != b : a.compareTo(b) != 0;
    }
}
