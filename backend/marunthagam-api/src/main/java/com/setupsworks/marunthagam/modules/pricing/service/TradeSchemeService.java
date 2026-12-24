package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyRules;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeState;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeKind;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules.Line;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules.Outcome;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules.Scheme;
import com.setupsworks.marunthagam.modules.pricing.repository.TradeSchemeStore;
import com.setupsworks.marunthagam.modules.pricing.repository.TradeSchemeStore.Row;
import com.setupsworks.marunthagam.modules.pricing.repository.TradeSchemeStore.Values;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Trade schemes (/wholesale/schemes: PRC-05 scheme %, PRC-10 value-based schemes, WHS-08 retailer / item overrides).
 * Reading and evaluating need {@code pricing.scheme.view}, adding and changing {@code pricing.scheme.manage}; the
 * tenant comes from the token. Rules are the builder's (Hub #1338, Prakalya to confirm), see {@link TradeSchemeRules}.
 * The kind, medicine and retailer of a scheme are fixed once saved (another scope is another scheme); a scheme is
 * switched off, never deleted, so the history stays; changes need the current version (If-Match); no two active
 * schemes of one scope overlap in dates (friendly check here, database trigger for concurrent saves).
 */
@Service
public class TradeSchemeService {

    public static final String VIEW = "pricing.scheme.view";
    public static final String MANAGE = "pricing.scheme.manage";

    static final int MIN_SEARCH = 2;
    static final int MAX_LINES = 200;
    private static final String DISCOUNT_ORDER_KEY = "pricing.discount_order";

    /** "Today" for a scheme's dates is the pharmacy's calendar day, not UTC's. */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final String EXCLUSION_VIOLATION = "23P01";

    private final TradeSchemeStore store;
    private final CatalogFacade catalog;
    private final CustomerLookup customers;
    private final PartyDiscounts partyDiscounts;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    TradeSchemeService(TradeSchemeStore store, CatalogFacade catalog, CustomerLookup customers,
            PartyDiscounts partyDiscounts, SettingsFacade settings, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.catalog = catalog;
        this.customers = customers;
        this.partyDiscounts = partyDiscounts;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Amounts and percentages are exact decimal text, never JSON numbers. */
    public record TradeScheme(UUID id, String name, TradeSchemeKind kind, UUID itemId, String itemName, UUID partyId,
            String partyName, String minSpend, String discountPct, UUID freeItemId, String freeItemName,
            String freeQty, LocalDate validFrom, LocalDate validTo, boolean active, SchemeState state, String notes,
            long version, Instant updatedAt) {
    }

    public record TradeSchemePage(List<TradeScheme> items, int page, int size, long totalItems, int totalPages) {
    }

    /** What a save asks for (already shape-checked by Bean Validation). Kind, item and party are ignored on a change. */
    public record SchemeInput(String name, TradeSchemeKind kind, UUID itemId, UUID partyId, String minSpend,
            String discountPct, UUID freeItemId, String freeQty, LocalDate validFrom, LocalDate validTo,
            Boolean active, String notes) {
    }

    public record BillLine(UUID itemId, String amount) {
    }

    public record EvaluateInput(UUID partyId, LocalDate date, List<BillLine> lines) {
    }

    public record SchemeLineResult(int index, UUID itemId, UUID schemeId, String schemeName, String schemePct,
            boolean retailerWise) {
    }

    public record SchemeValueResult(UUID schemeId, String schemeName, String discountPct, String spend, String minSpend,
            boolean retailerWise) {
    }

    public record SchemeFreeGoodsResult(UUID schemeId, String schemeName, UUID freeItemId, String freeItemName,
            String freeQty, String spend, String minSpend, boolean retailerWise) {
    }

    /** {@code tradeDiscountPct} and {@code cashDiscountPct} are the customer's defaults (null without a customer). */
    public record SchemeEvaluation(LocalDate date, String billSpend, List<SchemeLineResult> lines, SchemeValueResult valueDiscount,
            SchemeFreeGoodsResult freeGoods, String discountOrder, String tradeDiscountPct, String cashDiscountPct) {
    }

    @Transactional(readOnly = true)
    public TradeSchemePage list(String q, TradeSchemeKind kind, SchemeState state, UUID partyId, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = search(q);
        LocalDate today = today();
        long total = store.count(tenantId, search, kind, state, partyId, today);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<TradeScheme> rows = offset >= total ? List.of()
                : store.page(tenantId, search, kind, state, partyId, today, (int) offset, size).stream()
                        .map(r -> view(r, today)).toList();
        return new TradeSchemePage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public TradeScheme get(UUID id) {
        permissions.require(VIEW);
        return view(find(TenantContext.requireTenantId(), id), today());
    }

    @Transactional
    public TradeScheme create(SchemeInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.itemId() != null) {
            usableItem(in.itemId(), "itemId");
        }
        if (in.partyId() != null) {
            CustomerRef party = customers.find(tenantId, in.partyId()).orElseThrow(() -> new MarunthagamException(
                    HttpStatus.NOT_FOUND, "PRICING_PARTY_NOT_FOUND", "This retailer doesn't exist.")
                    .setProperty("field", "partyId"));
            if (!party.active() || party.merged()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PRICING_PARTY_INACTIVE",
                        "This retailer is not active, so it can't get a new scheme.").setProperty("field", "partyId");
            }
        }
        Values v = values(in.kind(), in, true);
        if (v.freeItemId() != null) {
            usableItem(v.freeItemId(), "freeItemId");
        }
        checkOverlap(tenantId, null, v);
        UUID id;
        try {
            id = store.insert(tenantId, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DataIntegrityViolationException e) {
            throw translate(e);
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.TRADE_SCHEME, id, "Trade scheme " + v.name())
                .after(snapshot(v)));
        return view(find(tenantId, id), today());
    }

    @Transactional
    public TradeScheme update(UUID id, String ifMatch, SchemeInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row current = find(tenantId, id);
        if (Versions.fromIfMatch(ifMatch) != current.version()) {
            throw conflict();
        }
        Values before = valuesOf(current);
        Values after = values(current.kind(), new SchemeInput(in.name(), current.kind(), current.itemId(),
                current.partyId(), in.minSpend(), in.discountPct(), in.freeItemId(), in.freeQty(), in.validFrom(),
                in.validTo(), in.active(), in.notes()), current.active());
        if (same(before, after)) {
            return view(current, today()); // nothing changed: no new version, no audit entry
        }
        if (after.freeItemId() != null && !after.freeItemId().equals(before.freeItemId())) {
            usableItem(after.freeItemId(), "freeItemId");
        }
        checkOverlap(tenantId, id, after);
        try {
            if (!store.update(tenantId, id, current.version(), after, TenantContext.userId().orElse(null),
                    clock.instant())) {
                throw conflict();
            }
        } catch (DataIntegrityViolationException e) {
            throw translate(e);
        }
        String what = before.active() && !after.active() ? "switched off"
                : !before.active() && after.active() ? "switched on" : "changed";
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TRADE_SCHEME, id,
                "Trade scheme " + after.name() + " " + what).before(snapshot(before)).after(snapshot(after)));
        return view(find(tenantId, id), today());
    }

    /**
     * What would apply to a bill: no document is created or changed. Read with {@code pricing.scheme.view}.
     */
    @Transactional(readOnly = true)
    public SchemeEvaluation evaluate(EvaluateInput in) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate day = in.date() == null ? today() : in.date();
        PartyDiscounts.Defaults defaults = null;
        if (in.partyId() != null) {
            customers.find(tenantId, in.partyId()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                    "PRICING_PARTY_NOT_FOUND", "This retailer doesn't exist.").setProperty("field", "partyId"));
            defaults = partyDiscounts.of(tenantId, in.partyId()).orElse(null);
        }
        List<Line> lines = new java.util.ArrayList<>();
        for (BillLine l : in.lines()) {
            lines.add(new Line(l.itemId(), new BigDecimal(l.amount().trim())));
        }
        List<Row> rows = store.allActive(tenantId, null);
        Map<UUID, Row> byId = new LinkedHashMap<>();
        rows.forEach(r -> byId.put(r.id(), r));
        Outcome out = TradeSchemeRules.evaluate(rows.stream().map(TradeSchemeService::scheme).toList(), in.partyId(),
                day, lines);

        List<SchemeLineResult> lineResults = new java.util.ArrayList<>();
        for (var pick : out.lines()) {
            Scheme s = pick.scheme();
            lineResults.add(new SchemeLineResult(pick.index(), lines.get(pick.index()).itemId(), s == null ? null : s.id(),
                    s == null ? null : s.name(), s == null ? null : pct(s.discountPct()),
                    s != null && s.partyId() != null));
        }
        SchemeValueResult value = out.valueDiscount() == null ? null : new SchemeValueResult(out.valueDiscount().id(),
                out.valueDiscount().name(), pct(out.valueDiscount().discountPct()), money(out.valueDiscountSpend()),
                money(out.valueDiscount().minSpend()), out.valueDiscount().partyId() != null);
        SchemeFreeGoodsResult free = null;
        if (out.freeGoods() != null) {
            Scheme s = out.freeGoods();
            free = new SchemeFreeGoodsResult(s.id(), s.name(), s.freeItemId(), byId.get(s.id()).freeItemName(),
                    qty(s.freeQty()), money(out.freeGoodsSpend()), money(s.minSpend()), s.partyId() != null);
        }
        return new SchemeEvaluation(day, money(out.billSpend()), lineResults, value, free,
                settings.option(DISCOUNT_ORDER_KEY), defaults == null ? null : pctOrNull(defaults.discountPct()),
                defaults == null ? null : pctOrNull(defaults.cashDiscountPct()));
    }

    // ---------------------------------------------------------------- rules

    /** Builds the values to save and enforces which fields each kind needs and which it must leave empty. */
    private Values values(TradeSchemeKind kind, SchemeInput in, boolean activeDefault) {
        String name = in.name() == null ? "" : in.name().trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > TradeSchemeRules.NAME_MAX) {
            throw invalid("PRICING_SCHEME_NAME_INVALID", "Give the scheme a name of up to "
                    + TradeSchemeRules.NAME_MAX + " characters.", "name");
        }
        if (in.validFrom() == null) {
            throw invalid("PRICING_DATES_INVALID", "Choose the first day.", "validFrom");
        }
        if (in.validTo() != null && in.validTo().isBefore(in.validFrom())) {
            throw invalid("PRICING_DATES_INVALID", "The last day can't be before the first day.", "validTo");
        }
        BigDecimal minSpend = null;
        BigDecimal pct = null;
        BigDecimal freeQty = null;
        UUID freeItem = null;
        switch (kind) {
            case ITEM_PERCENT -> {
                if (in.itemId() == null) {
                    throw invalid("PRICING_SCHEME_SHAPE_INVALID", "Choose the medicine this scheme is for.", "itemId");
                }
                pct = requirePct(in.discountPct());
                forbid(in.minSpend() != null, "minSpend", "A scheme % on a medicine has no spend threshold.");
                forbid(in.freeItemId() != null || in.freeQty() != null, "freeQty",
                        "A scheme % does not give free goods.");
            }
            case VALUE_PERCENT -> {
                minSpend = requireSpend(in.minSpend());
                pct = requirePct(in.discountPct());
                forbid(in.freeItemId() != null || in.freeQty() != null, "freeQty",
                        "A percentage scheme does not give free goods.");
            }
            case VALUE_FREE_GOODS -> {
                minSpend = requireSpend(in.minSpend());
                if (in.freeItemId() == null) {
                    throw invalid("PRICING_SCHEME_SHAPE_INVALID", "Choose the medicine given free.", "freeItemId");
                }
                freeItem = in.freeItemId();
                freeQty = FreeQtyRules.quantity(in.freeQty());
                if (freeQty == null) {
                    throw invalid("PRICING_QTY_INVALID", FreeQtyRules.QTY_MESSAGE, "freeQty");
                }
                forbid(in.discountPct() != null, "discountPct", "A free-goods scheme has no discount %.");
            }
        }
        String notes = in.notes() == null || in.notes().isBlank() ? null : in.notes().trim();
        boolean active = in.active() == null ? activeDefault : in.active();
        return new Values(name, kind, in.itemId(), in.partyId(), minSpend, pct, freeItem, freeQty, in.validFrom(),
                in.validTo(), active, notes);
    }

    private static BigDecimal requirePct(String text) {
        BigDecimal v = TradeSchemeRules.percent(text);
        if (v == null) {
            throw invalid("PRICING_DISCOUNT_INVALID", TradeSchemeRules.PCT_MESSAGE, "discountPct");
        }
        return v;
    }

    private static BigDecimal requireSpend(String text) {
        BigDecimal v = TradeSchemeRules.amount(text);
        if (v == null) {
            throw invalid("PRICING_AMOUNT_INVALID", TradeSchemeRules.AMOUNT_MESSAGE, "minSpend");
        }
        return v;
    }

    private static void forbid(boolean present, String field, String message) {
        if (present) {
            throw invalid("PRICING_SCHEME_SHAPE_INVALID", message, field);
        }
    }

    private void usableItem(UUID itemId, String field) {
        ItemRef item = catalog.findItem(itemId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRICING_ITEM_NOT_FOUND", "This medicine doesn't exist.").setProperty("field", field));
        if (!item.active() || item.discontinued()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PRICING_ITEM_INACTIVE",
                    "This medicine is not active, so it can't be used in a new scheme.").setProperty("field", field);
        }
    }

    /** The friendly check; the trigger repeats it under a lock for two saves at the same moment. */
    private void checkOverlap(UUID tenantId, UUID exceptId, Values v) {
        if (!v.active()) {
            return;
        }
        for (Row other : store.allActive(tenantId, exceptId)) {
            if (other.kind() == v.kind() && Objects.equals(other.itemId(), v.itemId())
                    && Objects.equals(other.partyId(), v.partyId())
                    && (other.minSpend() == null ? v.minSpend() == null
                            : v.minSpend() != null && other.minSpend().compareTo(v.minSpend()) == 0)
                    && FreeQtyRules.datesOverlap(v.validFrom(), v.validTo(), other.validFrom(), other.validTo())) {
                throw overlap().setProperty("otherSchemeId", other.id());
            }
        }
    }

    private static boolean same(Values a, Values b) {
        return a.name().equals(b.name()) && eq(a.minSpend(), b.minSpend()) && eq(a.discountPct(), b.discountPct())
                && Objects.equals(a.freeItemId(), b.freeItemId()) && eq(a.freeQty(), b.freeQty())
                && a.validFrom().equals(b.validFrom()) && Objects.equals(a.validTo(), b.validTo())
                && a.active() == b.active() && Objects.equals(a.notes(), b.notes());
    }

    private static boolean eq(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private static Values valuesOf(Row r) {
        return new Values(r.name(), r.kind(), r.itemId(), r.partyId(), r.minSpend(), r.discountPct(), r.freeItemId(),
                r.freeQty(), r.validFrom(), r.validTo(), r.active(), r.notes());
    }

    static Scheme scheme(Row r) {
        return new Scheme(r.id(), r.name(), r.kind(), r.itemId(), r.partyId(), r.minSpend(), r.discountPct(),
                r.freeItemId(), r.freeQty(), r.validFrom(), r.validTo(), r.active());
    }

    private Row find(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRICING_SCHEME_NOT_FOUND", "This scheme doesn't exist."));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private static String search(String q) {
        String search = q == null ? null : q.trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            return null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRICING_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        return search;
    }

    private static TradeScheme view(Row r, LocalDate today) {
        return new TradeScheme(r.id(), r.name(), r.kind(), r.itemId(), r.itemName(), r.partyId(), r.partyName(),
                money(r.minSpend()), pct(r.discountPct()), r.freeItemId(), r.freeItemName(), qty(r.freeQty()),
                r.validFrom(), r.validTo(), r.active(),
                TradeSchemeRules.state(r.active(), r.validFrom(), r.validTo(), today), r.notes(), r.version(),
                r.updatedAt());
    }

    private static String money(BigDecimal v) {
        return v == null ? null : v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static String pct(BigDecimal v) {
        return v == null ? null : v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static String pctOrNull(BigDecimal v) {
        return v == null || v.signum() == 0 ? null : pct(v);
    }

    private static String qty(BigDecimal v) {
        return v == null ? null : v.setScale(FreeQtyRules.QTY_SCALE, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static Map<String, Object> snapshot(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.name());
        m.put("kind", v.kind().name());
        m.put("itemId", v.itemId() == null ? null : v.itemId().toString());
        m.put("partyId", v.partyId() == null ? null : v.partyId().toString());
        m.put("minSpend", money(v.minSpend()));
        m.put("discountPct", pct(v.discountPct()));
        m.put("freeItemId", v.freeItemId() == null ? null : v.freeItemId().toString());
        m.put("freeQty", v.freeQty() == null ? null : FreeQtyRules.text(v.freeQty()));
        m.put("validFrom", v.validFrom().toString());
        m.put("validTo", v.validTo() == null ? null : v.validTo().toString());
        m.put("active", v.active());
        m.put("notes", v.notes());
        return m;
    }

    private static MarunthagamException invalid(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }

    private static MarunthagamException overlap() {
        return new MarunthagamException(HttpStatus.CONFLICT, "PRICING_SCHEME_OVERLAP",
                "A scheme with the same scope is already active on some of these dates. Change the dates or "
                        + "switch the other scheme off first.");
    }

    /** The trigger's overlap error becomes the same friendly answer; anything else is a real failure. */
    private static RuntimeException translate(DataIntegrityViolationException e) {
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
        if (cause instanceof SQLException sql && EXCLUSION_VIOLATION.equals(sql.getSQLState())) {
            return overlap();
        }
        return e;
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
