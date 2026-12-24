package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.sales.domain.SubStockistRules;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistStore;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistStore.Claim;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistStore.Figures;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistStore.Holding;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistStore.Line;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistStore.Profile;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistStore.Sale;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistStore.Settlement;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sub-stockist accounting (/wholesale/sub-stockists, WHS-18). Stock is sent on ordinary posted wholesale bills and claims
 * are ordinary customer claims; this service keeps the arrangement, the secondary sales the sub-stockist reports and the
 * settlements. They can report no more of a medicine than they hold. A settlement pays the agreed commission on the
 * period's secondary sales (recording the credit note that paid it) and lists the claims already credited; it posts
 * nothing itself. A period with an open claim, or overlapping a settled one, can't be settled, and a settled period's
 * sales can't be added to or cancelled.
 */
@Service
public class SubStockistService {

    public static final String VIEW = "sales.substockist.view";
    public static final String MANAGE = "sales.substockist.manage";

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Schema(name = "SubStockist")
    public record View(UUID id, UUID customerId, String name, LocalDate startDate, String commissionPercent, String territory,
            String notes, boolean active, long version) {
    }

    @Schema(name = "SubStockistPage")
    public record ProfilePage(List<View> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "SubStockistHolding")
    public record HoldingView(UUID itemId, String itemCode, String itemName, String supplied, String returned, String sold, String held) {
    }

    @Schema(name = "SubStockistSupply")
    public record SupplyView(UUID invoiceId, String docNo, LocalDate docDate, String taxable, String total) {
    }

    @Schema(name = "SubStockistSupplyPage")
    public record SupplyPage(List<SupplyView> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "SubStockistSaleLine")
    public record LineView(UUID itemId, String itemName, String batchNo, String qty, String freeQty, String rate, String amount) {
    }

    @Schema(name = "SubStockistSale")
    public record SaleView(UUID id, LocalDate docDate, String soldTo, String reference, String notes, String total, String status,
            String cancelReason, List<LineView> lines, long version) {
    }

    @Schema(name = "SubStockistSalePage")
    public record SalePage(List<SaleView> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "SubStockistClaim")
    public record ClaimView(UUID id, String docNo, LocalDate docDate, String type, String status, String claimed, String creditNoteNo,
            String credited) {
    }

    /** What settling the period would record. {@code openClaims} above 0 blocks it. */
    @Schema(name = "SubStockistSettlementPreview")
    public record Preview(LocalDate from, LocalDate to, String secondaryValue, String commissionPercent, String commissionAmount,
            int claimsCount, String claimsCredited, int openClaims) {
    }

    @Schema(name = "SubStockistSettlement")
    public record SettlementView(UUID id, LocalDate from, LocalDate to, String secondaryValue, String commissionPercent,
            String commissionAmount, int claimsCount, String claimsCredited, String creditNoteNo, LocalDate creditNoteDate,
            String notes, String status, String cancelReason, long version) {
    }

    public record Terms(LocalDate startDate, String commissionPercent, String territory, String notes, boolean active) {
    }

    public record LineInput(UUID itemId, String batchNo, String qty, String freeQty, String rate) {
    }

    public record SaleInput(LocalDate docDate, String soldTo, String reference, String notes, List<LineInput> lines) {
    }

    public record SettleInput(LocalDate from, LocalDate to, String creditNoteNo, LocalDate creditNoteDate, String notes) {
    }

    /** {@code replayed}: an earlier call with the same Idempotency-Key made it. */
    public record Made<T>(T value, boolean replayed) {
    }

    private final SubStockistStore store;
    private final CustomerLookup customers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    SubStockistService(SubStockistStore store, CustomerLookup customers, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.customers = customers;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- the arrangement

    @Transactional(readOnly = true)
    public ProfilePage list(Boolean active, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = blankToNull(q);
        long total = store.count(tenantId, active, search);
        List<View> items = store.page(tenantId, active, search, (long) page * size, size).stream().map(SubStockistService::view).toList();
        return new ProfilePage(items, page, size, total, pages(total, size));
    }

    @Transactional(readOnly = true)
    public View get(UUID id) {
        permissions.require(VIEW);
        return view(find(TenantContext.requireTenantId(), id));
    }

    @Transactional
    public View create(UUID customerId, Terms terms) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        boolean wholesale = customers.find(tenantId, customerId).map(c -> c.active() && !c.merged()).orElse(false)
                && !customers.isRetail(tenantId, customerId);
        if (!wholesale) {
            throw invalid("SUBSTOCKIST_CUSTOMER_INVALID", "Choose an active retailer.", "customerId");
        }
        Profile p = profile(Uuids.v7(), customerId, terms, 0);
        try {
            store.insert(tenantId, p, userId(), clock.instant());
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSTOCKIST_DUPLICATE", "This retailer is already a sub-stockist.");
        }
        Profile saved = find(tenantId, p.id());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUB_STOCKIST, saved.id(), "Added sub-stockist " + saved.name()).after(snapshot(saved)));
        return view(saved);
    }

    @Transactional
    public View update(UUID id, String ifMatch, Terms terms) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        store.lock(tenantId, id);
        Profile before = find(tenantId, id);
        requireVersion(before.version(), ifMatch);
        Profile next = profile(id, before.partyId(), terms, before.version());
        LocalDate first = store.firstActivity(tenantId, id);
        if (first != null && next.startDate().isAfter(first)) {
            throw invalid("SUBSTOCKIST_START_INVALID", "There are sales or settlements from " + first + ". The start date can't be after that.", "startDate");
        }
        if (!store.update(tenantId, next, userId(), clock.instant())) {
            throw conflict();
        }
        Profile after = find(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUB_STOCKIST, id, "Changed sub-stockist " + after.name())
                .before(snapshot(before)).after(snapshot(after)));
        return view(after);
    }

    // ---------------------------------------------------------------- stock, supplies, claims

    @Transactional(readOnly = true)
    public List<HoldingView> stock(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return store.holdings(tenantId, find(tenantId, id)).stream().map(h -> new HoldingView(h.itemId(), h.itemCode(), h.itemName(),
                qty(h.supplied()), qty(h.returned()), qty(h.sold()), qty(h.held()))).toList();
    }

    @Transactional(readOnly = true)
    public SupplyPage supplies(UUID id, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Profile p = find(tenantId, id);
        long total = store.supplyCount(tenantId, p);
        List<SupplyView> items = store.supplies(tenantId, p, (long) page * size, size).stream()
                .map(s -> new SupplyView(s.invoiceId(), s.docNo(), s.docDate(), money(s.taxable()), money(s.total()))).toList();
        return new SupplyPage(items, page, size, total, pages(total, size));
    }

    @Transactional(readOnly = true)
    public List<ClaimView> claims(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return store.claims(tenantId, find(tenantId, id)).stream().map(SubStockistService::view).toList();
    }

    // ---------------------------------------------------------------- secondary sales

    @Transactional(readOnly = true)
    public SalePage sales(UUID id, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        find(tenantId, id);
        long total = store.saleCount(tenantId, id);
        List<SaleView> items = store.sales(tenantId, id, (long) page * size, size).stream().map(SubStockistService::view).toList();
        return new SalePage(items, page, size, total, pages(total, size));
    }

    @Transactional
    public Made<SaleView> recordSale(UUID id, UUID key, SaleInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        requireKey(key);
        Profile p = find(tenantId, id);
        store.lock(tenantId, id);
        var earlier = store.saleByKey(tenantId, key);
        if (earlier.isPresent()) {
            requireSameOwner(earlier.get()[1], id);
            return new Made<>(view(sale(tenantId, id, earlier.get()[0])), true);
        }
        if (!p.active()) {
            throw invalid("SUBSTOCKIST_INACTIVE", "This sub-stockist is inactive.", null);
        }
        if (in.docDate().isBefore(p.startDate()) || in.docDate().isAfter(today())) {
            throw invalid("SUBSTOCKIST_DATE_INVALID", "Choose a date from " + p.startDate() + " to today.", "docDate");
        }
        requireUnsettled(tenantId, id, in.docDate());
        String soldTo = blankToNull(in.soldTo());
        if (soldTo == null) {
            throw invalid("SUBSTOCKIST_SOLD_TO_INVALID", "Enter who they sold to.", "soldTo");
        }
        List<Line> lines = lines(tenantId, p, in.lines());
        BigDecimal total = lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        Sale sale = new Sale(Uuids.v7(), in.docDate(), soldTo, blankToNull(in.reference()), blankToNull(in.notes()), total, "POSTED", null, lines, 0);
        store.insertSale(tenantId, id, sale, key, userId(), clock.instant());
        Sale saved = sale(tenantId, id, sale.id());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUB_STOCKIST_SALE, saved.id(), "Recorded a secondary sale of " + p.name())
                .after(snapshot(saved)));
        return new Made<>(view(saved), false);
    }

    @Transactional
    public SaleView cancelSale(UUID id, UUID saleId, String ifMatch, String reason) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Profile p = find(tenantId, id);
        store.lock(tenantId, id);
        Sale before = sale(tenantId, id, saleId);
        requireVersion(before.version(), ifMatch);
        if (!"POSTED".equals(before.status())) {
            throw invalid("SUBSTOCKIST_ALREADY_CANCELLED", "This sale is already cancelled.", null);
        }
        requireUnsettled(tenantId, id, before.docDate());
        if (!store.cancelSale(tenantId, saleId, before.version(), reason(reason), userId(), clock.instant())) {
            throw conflict();
        }
        Sale after = sale(tenantId, id, saleId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUB_STOCKIST_SALE, saleId, "Cancelled a secondary sale of " + p.name())
                .before(snapshot(before)).after(snapshot(after)));
        return view(after);
    }

    private List<Line> lines(UUID tenantId, Profile p, List<LineInput> asked) {
        if (asked == null || asked.isEmpty() || asked.size() > SubStockistRules.MAX_LINES) {
            throw invalid("SUBSTOCKIST_LINES_INVALID", "Add 1 to " + SubStockistRules.MAX_LINES + " medicines.", "lines");
        }
        Map<UUID, Holding> held = store.holdings(tenantId, p).stream().collect(Collectors.toMap(Holding::itemId, Function.identity()));
        Map<UUID, BigDecimal> taken = new HashMap<>();
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < asked.size(); i++) {
            LineInput a = asked.get(i);
            String at = "lines[" + i + "].";
            BigDecimal qty = SubStockistRules.parse(a.qty(), SubStockistRules.QTY_PATTERN);
            BigDecimal free = blankToNull(a.freeQty()) == null ? BigDecimal.ZERO : SubStockistRules.parse(a.freeQty(), SubStockistRules.QTY_PATTERN);
            BigDecimal rate = SubStockistRules.parse(a.rate(), SubStockistRules.RATE_PATTERN);
            if (qty == null || free == null || qty.add(free).signum() == 0) {
                throw invalid("SUBSTOCKIST_QTY_INVALID", SubStockistRules.QTY_MESSAGE, at + "qty");
            }
            if (rate == null) {
                throw invalid("SUBSTOCKIST_RATE_INVALID", SubStockistRules.RATE_MESSAGE, at + "rate");
            }
            Holding h = held.get(a.itemId());
            if (h == null) {
                throw invalid("SUBSTOCKIST_ITEM_NOT_SUPPLIED", "This medicine wasn't sent to them.", at + "itemId");
            }
            BigDecimal wanted = taken.merge(a.itemId(), qty.add(free), BigDecimal::add);
            if (wanted.compareTo(h.held()) > 0) {
                throw invalid("SUBSTOCKIST_STOCK_SHORT", "They hold only " + qty(h.held()) + " of " + h.itemName() + ".", at + "qty");
            }
            lines.add(new Line(a.itemId(), h.itemName(), blankToNull(a.batchNo()), qty, free, rate, SubStockistRules.amount(qty, rate)));
        }
        return lines;
    }

    // ---------------------------------------------------------------- settlements

    @Transactional(readOnly = true)
    public List<SettlementView> settlements(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        find(tenantId, id);
        return store.settlements(tenantId, id).stream().map(SubStockistService::view).toList();
    }

    @Transactional(readOnly = true)
    public Preview preview(UUID id, LocalDate from, LocalDate to) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Profile p = find(tenantId, id);
        requirePeriod(p, from, to);
        Figures f = store.figures(tenantId, p, from, to);
        BigDecimal percent = percentOf(p);
        return new Preview(from, to, money(f.secondaryValue()), money(percent), money(SubStockistRules.commission(f.secondaryValue(), percent)),
                f.claimsCount(), money(f.claimsCredited()), f.openClaims());
    }

    @Transactional
    public Made<SettlementView> settle(UUID id, UUID key, SettleInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        requireKey(key);
        Profile p = find(tenantId, id);
        store.lock(tenantId, id);
        var earlier = store.settlementByKey(tenantId, key);
        if (earlier.isPresent()) {
            requireSameOwner(earlier.get()[1], id);
            return new Made<>(view(settlement(tenantId, id, earlier.get()[0])), true);
        }
        requirePeriod(p, in.from(), in.to());
        if (store.settlements(tenantId, id).stream().anyMatch(s -> "SETTLED".equals(s.status())
                && SubStockistRules.overlaps(in.from(), in.to(), s.from(), s.to()))) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSTOCKIST_PERIOD_SETTLED", "Part of this period is already settled.");
        }
        Figures f = store.figures(tenantId, p, in.from(), in.to());
        if (f.openClaims() > 0) {
            throw invalid("SUBSTOCKIST_CLAIMS_OPEN", "Resolve, reject or cancel the open claims of this period first.", null);
        }
        BigDecimal percent = percentOf(p);
        BigDecimal commission = SubStockistRules.commission(f.secondaryValue(), percent);
        String creditNo = blankToNull(in.creditNoteNo());
        LocalDate creditDate = creditNo == null ? null : in.creditNoteDate();
        if (commission.signum() > 0 && creditNo == null) {
            throw invalid("SUBSTOCKIST_CREDIT_REQUIRED", "Enter the number of the credit note that pays the commission.", "creditNoteNo");
        }
        if (creditNo != null && (creditDate == null || creditDate.isBefore(in.from()) || creditDate.isAfter(today()))) {
            throw invalid("SUBSTOCKIST_CREDIT_DATE_INVALID", "Choose the credit note's date, from the first day of the period to today.", "creditNoteDate");
        }
        Settlement s = new Settlement(Uuids.v7(), in.from(), in.to(), f.secondaryValue(), percent, commission, f.claimsCount(),
                f.claimsCredited(), creditNo, creditDate, blankToNull(in.notes()), "SETTLED", null, 0);
        store.insertSettlement(tenantId, id, s, key, userId(), clock.instant());
        Settlement saved = settlement(tenantId, id, s.id());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUB_STOCKIST_SETTLEMENT, saved.id(), "Settled with " + p.name())
                .after(snapshot(saved)));
        return new Made<>(view(saved), false);
    }

    @Transactional
    public SettlementView cancelSettlement(UUID id, UUID settlementId, String ifMatch, String reason) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Profile p = find(tenantId, id);
        store.lock(tenantId, id);
        Settlement before = settlement(tenantId, id, settlementId);
        requireVersion(before.version(), ifMatch);
        if (!"SETTLED".equals(before.status())) {
            throw invalid("SUBSTOCKIST_ALREADY_CANCELLED", "This settlement is already cancelled.", null);
        }
        if (!store.cancelSettlement(tenantId, settlementId, before.version(), reason(reason), userId(), clock.instant())) {
            throw conflict();
        }
        Settlement after = settlement(tenantId, id, settlementId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUB_STOCKIST_SETTLEMENT, settlementId, "Cancelled a settlement with " + p.name())
                .before(snapshot(before)).after(snapshot(after)));
        return view(after);
    }

    // ---------------------------------------------------------------- rules and mapping

    private Profile profile(UUID id, UUID partyId, Terms t, long version) {
        if (t.startDate().isAfter(today())) {
            throw invalid("SUBSTOCKIST_START_INVALID", "The start date can't be in the future.", "startDate");
        }
        BigDecimal percent = null;
        if (blankToNull(t.commissionPercent()) != null) {
            percent = SubStockistRules.percent(t.commissionPercent());
            if (percent == null) {
                throw invalid("SUBSTOCKIST_COMMISSION_INVALID", SubStockistRules.PERCENT_MESSAGE, "commissionPercent");
            }
        }
        return new Profile(id, partyId, null, t.startDate(), percent, blankToNull(t.territory()), blankToNull(t.notes()), t.active(), version);
    }

    private void requirePeriod(Profile p, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isBefore(p.startDate()) || to.isBefore(from) || to.isAfter(today())) {
            throw invalid("SUBSTOCKIST_PERIOD_INVALID", "Choose a period from " + p.startDate() + " to today.", "from");
        }
    }

    private void requireUnsettled(UUID tenantId, UUID id, LocalDate date) {
        if (store.settlements(tenantId, id).stream().anyMatch(s -> "SETTLED".equals(s.status())
                && SubStockistRules.overlaps(date, date, s.from(), s.to()))) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSTOCKIST_PERIOD_SETTLED", date + " is already settled. Cancel the settlement first.");
        }
    }

    private static BigDecimal percentOf(Profile p) {
        return p.commissionPercent() == null ? BigDecimal.ZERO : p.commissionPercent();
    }

    private Profile find(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(() -> notFound("SUBSTOCKIST_NOT_FOUND", "This sub-stockist doesn't exist."));
    }

    private Sale sale(UUID tenantId, UUID id, UUID saleId) {
        return store.sale(tenantId, id, saleId).orElseThrow(() -> notFound("SUBSTOCKIST_SALE_NOT_FOUND", "This sale doesn't exist."));
    }

    private Settlement settlement(UUID tenantId, UUID id, UUID settlementId) {
        return store.settlements(tenantId, id).stream().filter(s -> s.id().equals(settlementId)).findFirst()
                .orElseThrow(() -> notFound("SUBSTOCKIST_SETTLEMENT_NOT_FOUND", "This settlement doesn't exist."));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static void requireKey(UUID key) {
        if (key == null) {
            throw invalid("COMMON_IDEMPOTENCY_KEY_REQUIRED", "Send an Idempotency-Key with this request.", null);
        }
    }

    private static void requireSameOwner(UUID owner, UUID asked) {
        if (!owner.equals(asked)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_IDEMPOTENCY_KEY_REUSED", "This request key was already used.");
        }
    }

    private static void requireVersion(long version, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != version) {
            throw conflict();
        }
    }

    private static String reason(String reason) {
        String r = blankToNull(reason);
        if (r == null || r.length() > SubStockistRules.REASON_MAX) {
            throw invalid("SUBSTOCKIST_REASON_INVALID", "Say why, in up to " + SubStockistRules.REASON_MAX + " characters.", "reason");
        }
        return r;
    }

    private static View view(Profile p) {
        return new View(p.id(), p.partyId(), p.name(), p.startDate(), p.commissionPercent() == null ? null : money(p.commissionPercent()),
                p.territory(), p.notes(), p.active(), p.version());
    }

    private static SaleView view(Sale s) {
        return new SaleView(s.id(), s.docDate(), s.soldTo(), s.reference(), s.notes(), money(s.total()), s.status(), s.cancelReason(),
                s.lines().stream().map(l -> new LineView(l.itemId(), l.itemName(), l.batchNo(), qty(l.qty()), qty(l.freeQty()), money(l.rate()),
                        money(l.amount()))).toList(), s.version());
    }

    private static ClaimView view(Claim c) {
        return new ClaimView(c.id(), c.docNo(), c.docDate(), c.type(), c.status(), money(c.claimed()), c.creditNoteNo(),
                c.credited() == null ? null : money(c.credited()));
    }

    private static SettlementView view(Settlement s) {
        return new SettlementView(s.id(), s.from(), s.to(), money(s.secondaryValue()), money(s.commissionPercent()), money(s.commissionAmount()),
                s.claimsCount(), money(s.claimsCredited()), s.creditNoteNo(), s.creditNoteDate(), s.notes(), s.status(), s.cancelReason(), s.version());
    }

    private static Map<String, Object> snapshot(Profile p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", p.name());
        m.put("startDate", p.startDate().toString());
        m.put("commissionPercent", p.commissionPercent() == null ? null : money(p.commissionPercent()));
        m.put("territory", p.territory());
        m.put("notes", p.notes());
        m.put("active", p.active());
        return m;
    }

    private static Map<String, Object> snapshot(Sale s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", s.docDate().toString());
        m.put("soldTo", s.soldTo());
        m.put("total", money(s.total()));
        m.put("status", s.status());
        m.put("cancelReason", s.cancelReason());
        m.put("lines", s.lines().stream().map(l -> l.itemName() + " " + qty(l.qty()) + " + " + qty(l.freeQty()) + " @ " + money(l.rate())).toList());
        return m;
    }

    private static Map<String, Object> snapshot(Settlement s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("from", s.from().toString());
        m.put("to", s.to().toString());
        m.put("secondaryValue", money(s.secondaryValue()));
        m.put("commission", money(s.commissionAmount()));
        m.put("creditNote", s.creditNoteNo());
        m.put("status", s.status());
        m.put("cancelReason", s.cancelReason());
        return m;
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String qty(BigDecimal v) {
        BigDecimal s = v.stripTrailingZeros();
        return (s.scale() < 0 ? s.setScale(0) : s).toPlainString();
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static int pages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }

    private static MarunthagamException invalid(String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
        return field == null ? e : e.setProperty("field", field);
    }

    private static MarunthagamException notFound(String code, String message) {
        return new MarunthagamException(HttpStatus.NOT_FOUND, code, message);
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
