package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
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
import com.setupsworks.marunthagam.modules.pricing.domain.TradeScheme;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeKind;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules.Line;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules.LinePick;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules.Outcome;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules.Scheme;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeTerms;
import com.setupsworks.marunthagam.modules.pricing.dto.request.CreateTradeSchemeRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.EvaluateSchemesRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.SchemeStateFilter;
import com.setupsworks.marunthagam.modules.pricing.dto.request.TradeSchemeKindFilter;
import com.setupsworks.marunthagam.modules.pricing.dto.request.UpdateTradeSchemeRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.response.SchemeEvaluationResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.TradeSchemePageResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.TradeSchemeResponse;
import com.setupsworks.marunthagam.modules.pricing.mapper.TradeSchemeMapper;
import com.setupsworks.marunthagam.modules.pricing.mapper.TwoDecimals;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingNameRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingNameRepository.ItemLabel;
import com.setupsworks.marunthagam.modules.pricing.repository.TradeSchemeRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Trade schemes (/wholesale/schemes: PRC-05 scheme %, PRC-10 value-based schemes, WHS-08 retailer / item overrides).
 * The controller checks the permission; the tenant comes from the token. Rules are the builder's (Hub #1338, Prakalya to confirm), see {@link TradeSchemeRules}.
 * The kind, medicine and retailer of a scheme are fixed once saved (another scope is another scheme); a scheme is
 * switched off, never deleted, so the history stays; changes need the current version (If-Match); no two active
 * schemes of one scope overlap in dates (friendly check here, database trigger for concurrent saves).
 */
@Service
public class TradeSchemeService {

    private static final String DISCOUNT_ORDER_KEY = "pricing.discount_order";

    /** Stands for "no retailer" where a query needs a value. */
    private static final UUID NONE = new UUID(0, 0);

    private final TradeSchemeRepository schemes;
    private final PricingNameRepository names;
    private final TradeSchemeMapper mapper;
    private final CatalogFacade catalog;
    private final CustomerLookup customers;
    private final PartyDiscounts partyDiscounts;
    private final SettingsFacade settings;
    private final AuditRecorder audit;
    private final Clock clock;

    TradeSchemeService(TradeSchemeRepository schemes, PricingNameRepository names, TradeSchemeMapper mapper,
            CatalogFacade catalog, CustomerLookup customers, PartyDiscounts partyDiscounts, SettingsFacade settings,
            AuditRecorder audit, Clock clock) {
        this.schemes = schemes;
        this.names = names;
        this.mapper = mapper;
        this.catalog = catalog;
        this.customers = customers;
        this.partyDiscounts = partyDiscounts;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
    }

    /** What a save asks for (already shape-checked by Bean Validation). */
    private record Input(String name, TradeSchemeKind kind, UUID itemId, UUID partyId, String minSpend, String discountPct,
            UUID freeItemId, String freeQty, LocalDate validFrom, LocalDate validTo, boolean active, String notes) {
    }

    @Transactional(readOnly = true)
    public TradeSchemePageResponse list(String q, TradeSchemeKindFilter kind, SchemeStateFilter state, UUID partyId,
            int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String pattern = SchemeSearch.pattern(q);
        List<String> kinds = kind != null ? List.of(kind.name())
                : Arrays.stream(TradeSchemeKind.values()).map(Enum::name).toList();
        String wanted = state == null ? SchemeSearch.ALL : state.name();
        boolean anyParty = partyId == null;
        UUID party = anyParty ? NONE : partyId;
        LocalDate today = SchemeSearch.today(clock);
        long total = schemes.countMatching(tenantId, pattern, kinds, wanted, anyParty, party, today);
        List<TradeScheme> found = schemes.findMatching(tenantId, pattern, kinds, wanted, anyParty, party, today,
                (long) page * size, size);
        return new TradeSchemePageResponse(responses(tenantId, found), page, size, total,
                (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public TradeSchemeResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return response(tenantId, schemes.findByTenantIdAndId(tenantId, id).orElseThrow(TradeSchemeService::notFound));
    }

    @Transactional
    public TradeSchemeResponse create(CreateTradeSchemeRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        if (r.itemId() != null) {
            usableItem(r.itemId(), "itemId");
        }
        if (r.partyId() != null) {
            CustomerRef party = retailer(tenantId, r.partyId());
            if (!party.active() || party.merged()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PRICING_PARTY_INACTIVE",
                        "This retailer is not active, so it can't get a new scheme.").setProperty("field", "partyId");
            }
        }
        TradeSchemeTerms terms = checked(new Input(r.name(), r.kind(), r.itemId(), r.partyId(), r.minSpend(),
                r.discountPct(), r.freeItemId(), r.freeQty(), r.validFrom(), r.validTo(), true, r.notes()));
        if (terms.freeItemId() != null) {
            usableItem(terms.freeItemId(), "freeItemId");
        }
        checkOverlap(tenantId, null, terms);
        TradeScheme scheme = save(new TradeScheme(tenantId, terms, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.TRADE_SCHEME, scheme.getId(),
                "Trade scheme " + terms.name()).after(snapshot(terms)));
        return response(tenantId, scheme);
    }

    @Transactional
    public TradeSchemeResponse update(UUID id, UpdateTradeSchemeRequest r, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        TradeScheme scheme = schemes.findForUpdate(tenantId, id).orElseThrow(TradeSchemeService::notFound);
        if (scheme.getVersion() != version) {
            throw PricingErrors.versionConflict();
        }
        TradeSchemeTerms before = scheme.terms();
        TradeSchemeTerms after = checked(new Input(r.name(), before.kind(), before.itemId(), before.partyId(), r.minSpend(),
                r.discountPct(), r.freeItemId(), r.freeQty(), r.validFrom(), r.validTo(), r.active(), r.notes()));
        if (same(before, after)) {
            return response(tenantId, scheme); // nothing changed: no new version, no audit entry
        }
        if (after.freeItemId() != null && !after.freeItemId().equals(before.freeItemId())) {
            usableItem(after.freeItemId(), "freeItemId");
        }
        checkOverlap(tenantId, id, after);
        scheme.change(after, userId(), clock.instant());
        scheme = save(scheme);
        String what = before.active() && !after.active() ? "switched off"
                : !before.active() && after.active() ? "switched on" : "changed";
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TRADE_SCHEME, id,
                "Trade scheme " + after.name() + " " + what).before(snapshot(before)).after(snapshot(after)));
        return response(tenantId, scheme);
    }

    /** Writes at once, so the trigger's refusal of an overlap is answered here. */
    private TradeScheme save(TradeScheme scheme) {
        try {
            return schemes.saveAndFlush(scheme);
        } catch (DataIntegrityViolationException e) {
            throw SchemeSearch.overlaps(e) ? overlap() : e;
        }
    }

    /** What would apply to a bill: no document is created or changed. */
    @Transactional(readOnly = true)
    public SchemeEvaluationResponse evaluate(EvaluateSchemesRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate day = r.date() == null ? SchemeSearch.today(clock) : r.date();
        PartyDiscounts.Defaults defaults = null;
        if (r.partyId() != null) {
            retailer(tenantId, r.partyId());
            defaults = partyDiscounts.of(tenantId, r.partyId()).orElse(null);
        }
        List<Line> lines = r.lines().stream().map(l -> new Line(l.itemId(), new BigDecimal(l.amount().trim()))).toList();
        Outcome out = TradeSchemeRules.evaluate(schemes.findActive(tenantId).stream().map(TradeScheme::rule).toList(),
                r.partyId(), day, lines);
        return new SchemeEvaluationResponse(day, TwoDecimals.text(out.billSpend()),
                out.lines().stream().map(p -> line(p, lines)).toList(), valueDiscount(out), freeGoods(tenantId, out),
                settings.option(DISCOUNT_ORDER_KEY), defaults == null ? null : pctOrNull(defaults.discountPct()),
                defaults == null ? null : pctOrNull(defaults.cashDiscountPct()));
    }

    private static SchemeEvaluationResponse.Line line(LinePick pick, List<Line> lines) {
        Scheme s = pick.scheme();
        UUID itemId = lines.get(pick.index()).itemId();
        return s == null ? new SchemeEvaluationResponse.Line(pick.index(), itemId, null, null, null, false)
                : new SchemeEvaluationResponse.Line(pick.index(), itemId, s.id(), s.name(),
                        TwoDecimals.text(s.discountPct()), s.partyId() != null);
    }

    private static SchemeEvaluationResponse.ValueDiscount valueDiscount(Outcome out) {
        Scheme s = out.valueDiscount();
        return s == null ? null : new SchemeEvaluationResponse.ValueDiscount(s.id(), s.name(),
                TwoDecimals.text(s.discountPct()), TwoDecimals.text(out.valueDiscountSpend()),
                TwoDecimals.text(s.minSpend()), s.partyId() != null);
    }

    private SchemeEvaluationResponse.FreeGoods freeGoods(UUID tenantId, Outcome out) {
        Scheme s = out.freeGoods();
        return s == null ? null : new SchemeEvaluationResponse.FreeGoods(s.id(), s.name(), s.freeItemId(),
                names.items(tenantId, List.of(s.freeItemId())).get(s.freeItemId()).getName(), mapper.qty(s.freeQty()),
                TwoDecimals.text(out.freeGoodsSpend()), TwoDecimals.text(s.minSpend()), s.partyId() != null);
    }

    // ---------------------------------------------------------------- rules

    /** Builds the values to save and enforces which fields each kind needs and which it must leave empty. */
    private static TradeSchemeTerms checked(Input in) {
        String name = in.name() == null ? "" : SearchText.tidy(in.name());
        if (name.isEmpty() || name.length() > TradeSchemeRules.NAME_MAX) {
            throw PricingErrors.invalid("PRICING_SCHEME_NAME_INVALID", "Give the scheme a name of up to "
                    + TradeSchemeRules.NAME_MAX + " characters.", "name");
        }
        if (in.validFrom() == null) {
            throw PricingErrors.invalid("PRICING_DATES_INVALID", "Choose the first day.", "validFrom");
        }
        if (in.validTo() != null && in.validTo().isBefore(in.validFrom())) {
            throw PricingErrors.invalid("PRICING_DATES_INVALID", "The last day can't be before the first day.", "validTo");
        }
        BigDecimal minSpend = null;
        BigDecimal pct = null;
        BigDecimal freeQty = null;
        UUID freeItem = null;
        switch (in.kind()) {
            case ITEM_PERCENT -> {
                if (in.itemId() == null) {
                    throw PricingErrors.invalid("PRICING_SCHEME_SHAPE_INVALID", "Choose the medicine this scheme is for.", "itemId");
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
                    throw PricingErrors.invalid("PRICING_SCHEME_SHAPE_INVALID", "Choose the medicine given free.", "freeItemId");
                }
                freeItem = in.freeItemId();
                freeQty = FreeQtyRules.quantity(in.freeQty());
                if (freeQty == null) {
                    throw PricingErrors.invalid("PRICING_QTY_INVALID", FreeQtyRules.QTY_MESSAGE, "freeQty");
                }
                forbid(in.discountPct() != null, "discountPct", "A free-goods scheme has no discount %.");
            }
        }
        String notes = in.notes() == null || in.notes().isBlank() ? null : in.notes().trim();
        return new TradeSchemeTerms(name, in.kind(), in.itemId(), in.partyId(), minSpend, pct, freeItem, freeQty, in.validFrom(),
                in.validTo(), in.active(), notes);
    }

    private static BigDecimal requirePct(String text) {
        BigDecimal v = TradeSchemeRules.percent(text);
        if (v == null) {
            throw PricingErrors.invalid("PRICING_DISCOUNT_INVALID", TradeSchemeRules.PCT_MESSAGE, "discountPct");
        }
        return v;
    }

    private static BigDecimal requireSpend(String text) {
        BigDecimal v = TradeSchemeRules.amount(text);
        if (v == null) {
            throw PricingErrors.invalid("PRICING_AMOUNT_INVALID", TradeSchemeRules.AMOUNT_MESSAGE, "minSpend");
        }
        return v;
    }

    private static void forbid(boolean present, String field, String message) {
        if (present) {
            throw PricingErrors.invalid("PRICING_SCHEME_SHAPE_INVALID", message, field);
        }
    }

    private void usableItem(UUID itemId, String field) {
        ItemRef item = catalog.findItem(itemId)
                .orElseThrow(() -> PricingErrors.itemNotFound().setProperty("field", field));
        if (!item.active() || item.discontinued()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PRICING_ITEM_INACTIVE",
                    "This medicine is not active, so it can't be used in a new scheme.").setProperty("field", field);
        }
    }

    private CustomerRef retailer(UUID tenantId, UUID partyId) {
        return customers.find(tenantId, partyId).orElseThrow(() -> PricingErrors
                .notFound("PRICING_PARTY_NOT_FOUND", "This retailer doesn't exist.").setProperty("field", "partyId"));
    }

    /** The friendly check; the trigger repeats it under a lock for two saves at the same moment. */
    private void checkOverlap(UUID tenantId, UUID exceptId, TradeSchemeTerms v) {
        if (!v.active()) {
            return;
        }
        for (TradeScheme other : schemes.findActive(tenantId)) {
            if (!other.getId().equals(exceptId) && other.getKind() == v.kind()
                    && Objects.equals(other.getItemId(), v.itemId()) && Objects.equals(other.getPartyId(), v.partyId())
                    && eq(other.getMinSpend(), v.minSpend()) && FreeQtyRules.datesOverlap(v.validFrom(), v.validTo(),
                            other.getValidFrom(), other.getValidTo())) {
                throw overlap().setProperty("otherSchemeId", other.getId());
            }
        }
    }

    private static boolean same(TradeSchemeTerms a, TradeSchemeTerms b) {
        return a.name().equals(b.name()) && eq(a.minSpend(), b.minSpend()) && eq(a.discountPct(), b.discountPct())
                && Objects.equals(a.freeItemId(), b.freeItemId()) && eq(a.freeQty(), b.freeQty())
                && a.validFrom().equals(b.validFrom()) && Objects.equals(a.validTo(), b.validTo())
                && a.active() == b.active() && Objects.equals(a.notes(), b.notes());
    }

    private static boolean eq(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private TradeSchemeResponse response(UUID tenantId, TradeScheme scheme) {
        return responses(tenantId, List.of(scheme)).getFirst();
    }

    private List<TradeSchemeResponse> responses(UUID tenantId, List<TradeScheme> found) {
        Map<UUID, ItemLabel> items = names.items(tenantId, found.stream()
                .flatMap(s -> Stream.of(s.getItemId(), s.getFreeItemId())).filter(Objects::nonNull).distinct().toList());
        Map<UUID, String> parties = names.parties(tenantId,
                found.stream().map(TradeScheme::getPartyId).filter(Objects::nonNull).distinct().toList());
        LocalDate today = SchemeSearch.today(clock);
        return found.stream().map(s -> mapper.toResponse(s, itemName(items, s.getItemId()),
                s.getPartyId() == null ? null : parties.get(s.getPartyId()), itemName(items, s.getFreeItemId()),
                s.stateOn(today))).toList();
    }

    private static String itemName(Map<UUID, ItemLabel> items, UUID id) {
        return id == null || !items.containsKey(id) ? null : items.get(id).getName();
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static String pctOrNull(BigDecimal v) {
        return v == null || v.signum() == 0 ? null : TwoDecimals.text(v);
    }

    private static Map<String, Object> snapshot(TradeSchemeTerms v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.name());
        m.put("kind", v.kind().name());
        m.put("itemId", v.itemId() == null ? null : v.itemId().toString());
        m.put("partyId", v.partyId() == null ? null : v.partyId().toString());
        m.put("minSpend", TwoDecimals.text(v.minSpend()));
        m.put("discountPct", TwoDecimals.text(v.discountPct()));
        m.put("freeItemId", v.freeItemId() == null ? null : v.freeItemId().toString());
        m.put("freeQty", v.freeQty() == null ? null : FreeQtyRules.text(v.freeQty()));
        m.put("validFrom", v.validFrom().toString());
        m.put("validTo", v.validTo() == null ? null : v.validTo().toString());
        m.put("active", v.active());
        m.put("notes", v.notes());
        return m;
    }

    private static MarunthagamException notFound() {
        return PricingErrors.notFound("PRICING_SCHEME_NOT_FOUND", "This scheme doesn't exist.");
    }

    private static MarunthagamException overlap() {
        return new MarunthagamException(ErrorKind.CONFLICT, "PRICING_SCHEME_OVERLAP",
                "A scheme with the same scope is already active on some of these dates. Change the dates or "
                        + "switch the other scheme off first.");
    }
}
