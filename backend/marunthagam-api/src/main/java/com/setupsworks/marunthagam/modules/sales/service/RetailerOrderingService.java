package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;
import com.setupsworks.marunthagam.modules.inventory.api.StockReservations;
import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.modules.pricing.api.SaleSchemes;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrder;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderLine;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesOrderCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesOrderLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DistributorRateResponse;
import com.setupsworks.marunthagam.modules.sales.repository.SalesOrderRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link RetailerOrdering}: the distributor's price list, schemes and stock as one retailer gets them. The discount is
 * the highest single one of the medicine's scheme, the company discount and the customer's own (they don't add up),
 * never above the customer's maximum. The sales order is written by {@link SalesOrderService}, which audits it.
 */
@Service
class RetailerOrderingService implements RetailerOrdering {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final DistributorRateService rates;
    private final PartyDiscounts discounts;
    private final SaleSchemes schemes;
    private final SaleStock stock;
    private final StockReservations reservations;
    private final SettingsFacade settings;
    private final SalesOrderService orders;
    private final SalesOrderRepository store;
    private final Clock clock;

    RetailerOrderingService(DistributorRateService rates, PartyDiscounts discounts, SaleSchemes schemes, SaleStock stock,
            StockReservations reservations, SettingsFacade settings, SalesOrderService orders, SalesOrderRepository store, Clock clock) {
        this.rates = rates;
        this.discounts = discounts;
        this.schemes = schemes;
        this.stock = stock;
        this.reservations = reservations;
        this.settings = settings;
        this.orders = orders;
        this.store = store;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Quotes quote(UUID branchId, UUID customerId, List<Ask> asks) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        List<UUID> ids = asks.stream().map(Ask::itemId).toList();
        SaleSchemes.Schemes scheme = schemes.of(tenantId, customerId, ids, today);
        PartyDiscounts.Defaults own = discounts.of(tenantId, customerId).orElse(null);
        BigDecimal cap = own == null ? null : own.maxDiscountPct();
        Map<UUID, BigDecimal> onHand = new HashMap<>();
        stock.sellable(tenantId, branchId, ids, today.minusDays(1).plusDays(settings.number("stock.expiry_block_days")))
                .forEach(b -> onHand.merge(b.itemId(), b.onHandQty(), BigDecimal::add));
        List<Quote> out = new ArrayList<>();
        for (Ask a : asks) {
            DistributorRateResponse r = rates.resolve(tenantId, customerId, a.itemId());
            BigDecimal pct = BigDecimal.ZERO;
            String why = null;
            SaleSchemes.ItemDiscount s = scheme.discounts().get(a.itemId());
            if (s != null && s.pct().compareTo(pct) > 0) {
                pct = s.pct();
                why = s.name();
            }
            if (r.companyDiscountPct() != null && new BigDecimal(r.companyDiscountPct()).compareTo(pct) > 0) {
                pct = new BigDecimal(r.companyDiscountPct());
                why = "Company discount";
            }
            if (own != null && own.discountPct() != null && own.discountPct().compareTo(pct) > 0) {
                pct = own.discountPct();
                why = "Your discount";
            }
            if (cap != null && pct.compareTo(cap) > 0) {
                pct = cap;
            }
            SaleSchemes.FreeSlab free = scheme.free().get(a.itemId());
            BigDecimal rate = r.rate() == null || new BigDecimal(r.rate()).signum() <= 0 ? null : new BigDecimal(r.rate());
            BigDecimal available = onHand.getOrDefault(a.itemId(), BigDecimal.ZERO)
                    .subtract(reservations.reservedQty(tenantId, branchId, a.itemId())).max(BigDecimal.ZERO);
            out.add(new Quote(a.itemId(), rate, pct, pct.signum() > 0 ? why : null,
                    free == null ? BigDecimal.ZERO : free.freeFor(a.qty()),
                    free == null ? null : plain(free.buyQty()) + " + " + plain(free.freeQty()) + " free", available));
        }
        return new Quotes(out, scheme.offers());
    }

    @Override
    @Transactional
    public Placed place(String source, UUID branchId, UUID customerId, LocalDate expectedDate, String notes, List<Line> lines, UUID key) {
        if (!ONLINE_SOURCES.contains(source) && !VISIT.equals(source)) {
            throw new IllegalArgumentException("Not a source placed here: " + source);
        }
        var o = orders.insert(TenantContext.requireTenantId(), new SalesOrderCreateRequest(customerId, branchId, source,
                expectedDate, notes, lines.stream().map(l -> new SalesOrderLineRequest(l.itemId(), plain(l.qty()),
                        plain(l.freeQty()), plain(l.rate()), plain(l.discountPct()))).toList()), key, () -> branchId).order();
        return new Placed(o.id(), o.docNo());
    }

    @Override
    @Transactional
    public boolean withdraw(UUID orderId, String reason) {
        return orders.withdraw(TenantContext.requireTenantId(), orderId, reason);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Placed> placed(UUID key) {
        return store.findByTenantIdAndIdempotencyKey(TenantContext.requireTenantId(), key)
                .map(o -> new Placed(o.getId(), o.getDocNo()));
    }

    @Override
    @Transactional(readOnly = true)
    public OrderPage orders(UUID customerId, int page, int size) {
        var found = store.findOfCustomer(TenantContext.requireTenantId(), customerId, Paging.at(page, size));
        return new OrderPage(found.map(o -> view(o, List.of())).getContent(), found.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrderView> order(UUID customerId, UUID orderId) {
        return store.findByTenantIdAndId(TenantContext.requireTenantId(), orderId)
                .filter(o -> o.getCustomerId().equals(customerId)).map(o -> view(o, o.getLines()));
    }

    static OrderView view(SalesOrder o, List<SalesOrderLine> lines) {
        return new OrderView(o.getId(), o.getDocNo(), o.getDocDate(), o.getExpectedDate(), o.getSource(), o.getStatus().name(),
                o.getNotes(), o.getCancelReason(), o.getSubtotal(), o.getLineCount(), lines.stream().map(l -> new OrderLine(l.getItemCode(),
                        l.getItemName(), l.getQty(), l.getFreeQty(), l.getRate(), l.getDiscountPct(), l.getAmount())).toList());
    }

    private static String plain(BigDecimal v) {
        return v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }
}
