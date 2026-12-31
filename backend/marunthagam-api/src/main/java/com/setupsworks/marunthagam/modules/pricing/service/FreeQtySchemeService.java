package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyRules;
import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyScheme;
import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyTerms;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeUse;
import com.setupsworks.marunthagam.modules.pricing.dto.request.CreateFreeQtySchemeRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.SchemeStateFilter;
import com.setupsworks.marunthagam.modules.pricing.dto.request.SchemeUseFilter;
import com.setupsworks.marunthagam.modules.pricing.dto.request.UpdateFreeQtySchemeRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.response.FreeQtySchemePageResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.FreeQtySchemeResponse;
import com.setupsworks.marunthagam.modules.pricing.mapper.FreeQtySchemeMapper;
import com.setupsworks.marunthagam.modules.pricing.repository.FreeQtySchemeRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingNameRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingNameRepository.ItemLabel;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Free-quantity schemes (/wholesale/free-quantity, PRC-04): "buy 10, get 1 free" per medicine, for sales, purchases or
 * both, between two dates. The controller checks the permission; the tenant comes from the token. Rules are the builder's (Hub #1126, Prakalya to confirm), see {@link FreeQtyRules}:
 * the medicine of a scheme is fixed once saved (another medicine is another scheme); a new scheme needs an active,
 * not discontinued medicine; changes need the current version (If-Match); a scheme is switched off, never deleted, so
 * the history stays; two active schemes of one medicine may not overlap in use and dates (checked here for a friendly
 * answer and by a database trigger for concurrent saves).
 */
@Service
public class FreeQtySchemeService {

    private final FreeQtySchemeRepository schemes;
    private final PricingNameRepository names;
    private final FreeQtySchemeMapper mapper;
    private final CatalogFacade catalog;
    private final AuditRecorder audit;
    private final Clock clock;

    FreeQtySchemeService(FreeQtySchemeRepository schemes, PricingNameRepository names, FreeQtySchemeMapper mapper,
            CatalogFacade catalog, AuditRecorder audit, Clock clock) {
        this.schemes = schemes;
        this.names = names;
        this.mapper = mapper;
        this.catalog = catalog;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public FreeQtySchemePageResponse list(String q, SchemeUseFilter use, SchemeStateFilter state, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String pattern = SchemeSearch.pattern(q);
        // "Used on sales" lists the sales-only and the both-ways schemes; BOTH lists only the both-ways ones.
        Set<String> uses = use == null ? Set.of("SALE", "PURCHASE", "BOTH") : new HashSet<>(List.of(use.name(), "BOTH"));
        String wanted = state == null ? SchemeSearch.ALL : state.name();
        LocalDate today = SchemeSearch.today(clock);
        long total = schemes.countMatching(tenantId, pattern, uses, wanted, today);
        List<FreeQtyScheme> found = schemes.findMatching(tenantId, pattern, uses, wanted, today, (long) page * size, size);
        return new FreeQtySchemePageResponse(responses(tenantId, found), page, size, total,
                (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public FreeQtySchemeResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return response(tenantId, schemes.findByTenantIdAndId(tenantId, id).orElseThrow(FreeQtySchemeService::notFound));
    }

    @Transactional
    public FreeQtySchemeResponse create(CreateFreeQtySchemeRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        ItemRef item = catalog.findItem(r.itemId())
                .orElseThrow(() -> PricingErrors.itemNotFound().setProperty("field", "itemId"));
        if (!item.active() || item.discontinued()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PRICING_ITEM_INACTIVE",
                    "This medicine is not active, so it can't get a new scheme.").setProperty("field", "itemId");
        }
        FreeQtyTerms terms = checked(r.itemId(), r.appliesTo(), r.buyQty(), r.freeQty(), r.validFrom(), r.validTo(), true,
                r.notes());
        checkOverlap(tenantId, null, terms);
        FreeQtyScheme scheme = save(new FreeQtyScheme(tenantId, terms, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FREE_QTY_SCHEME, scheme.getId(),
                "Free-quantity scheme " + label(terms) + " for " + item.name()).after(snapshot(terms)));
        return response(tenantId, scheme);
    }

    @Transactional
    public FreeQtySchemeResponse update(UUID id, UpdateFreeQtySchemeRequest r, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        FreeQtyScheme scheme = schemes.findForUpdate(tenantId, id).orElseThrow(FreeQtySchemeService::notFound);
        if (scheme.getVersion() != version) {
            throw PricingErrors.versionConflict();
        }
        FreeQtyTerms before = scheme.terms();
        FreeQtyTerms after = checked(before.itemId(), r.appliesTo(), r.buyQty(), r.freeQty(), r.validFrom(), r.validTo(),
                r.active(), r.notes());
        if (same(before, after)) {
            return response(tenantId, scheme); // nothing changed: no new version, no audit entry
        }
        checkOverlap(tenantId, id, after);
        scheme.change(after, userId(), clock.instant());
        FreeQtySchemeResponse saved = response(tenantId, save(scheme));
        String what = before.active() && !after.active() ? "switched off"
                : !before.active() && after.active() ? "switched on" : "changed";
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FREE_QTY_SCHEME, id,
                "Free-quantity scheme for " + saved.itemName() + " " + what).before(snapshot(before))
                .after(snapshot(after)));
        return saved;
    }

    /** Writes at once, so the trigger's refusal of an overlap is answered here. */
    private FreeQtyScheme save(FreeQtyScheme scheme) {
        try {
            return schemes.saveAndFlush(scheme);
        } catch (DataIntegrityViolationException e) {
            throw SchemeSearch.overlaps(e) ? overlap() : e;
        }
    }

    // ---------------------------------------------------------------- rules

    private static FreeQtyTerms checked(UUID itemId, SchemeUse appliesTo, String buyQty, String freeQty, LocalDate validFrom,
            LocalDate validTo, boolean active, String notes) {
        BigDecimal buy = FreeQtyRules.quantity(buyQty);
        if (buy == null) {
            throw PricingErrors.invalid("PRICING_QTY_INVALID", FreeQtyRules.QTY_MESSAGE, "buyQty");
        }
        BigDecimal free = FreeQtyRules.quantity(freeQty);
        if (free == null) {
            throw PricingErrors.invalid("PRICING_QTY_INVALID", FreeQtyRules.QTY_MESSAGE, "freeQty");
        }
        if (validTo != null && validTo.isBefore(validFrom)) {
            throw PricingErrors.invalid("PRICING_DATES_INVALID", "The last day can't be before the first day.", "validTo");
        }
        return new FreeQtyTerms(itemId, appliesTo, buy, free, validFrom, validTo, active,
                notes == null || notes.isBlank() ? null : notes.trim());
    }

    /** The friendly check; the trigger repeats it under a lock for two saves at the same moment. */
    private void checkOverlap(UUID tenantId, UUID exceptId, FreeQtyTerms v) {
        if (!v.active()) {
            return;
        }
        for (FreeQtyScheme other : schemes.findActive(tenantId, List.of(v.itemId()))) {
            if (!other.getId().equals(exceptId) && other.getAppliesTo().overlaps(v.appliesTo()) && FreeQtyRules
                    .datesOverlap(v.validFrom(), v.validTo(), other.getValidFrom(), other.getValidTo())) {
                throw overlap().setProperty("otherSchemeId", other.getId());
            }
        }
    }

    private static boolean same(FreeQtyTerms a, FreeQtyTerms b) {
        return a.appliesTo() == b.appliesTo() && a.buyQty().compareTo(b.buyQty()) == 0
                && a.freeQty().compareTo(b.freeQty()) == 0 && a.validFrom().equals(b.validFrom())
                && Objects.equals(a.validTo(), b.validTo()) && a.active() == b.active()
                && Objects.equals(a.notes(), b.notes());
    }

    private FreeQtySchemeResponse response(UUID tenantId, FreeQtyScheme scheme) {
        return responses(tenantId, List.of(scheme)).getFirst();
    }

    private List<FreeQtySchemeResponse> responses(UUID tenantId, List<FreeQtyScheme> found) {
        Map<UUID, ItemLabel> items = names.items(tenantId,
                found.stream().map(FreeQtyScheme::getItemId).distinct().toList());
        LocalDate today = SchemeSearch.today(clock);
        return found.stream().map(s -> {
            ItemLabel item = items.get(s.getItemId());
            return mapper.toResponse(s, item.getCode(), item.getName(), s.stateOn(today));
        }).toList();
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static String label(FreeQtyTerms v) {
        return FreeQtyRules.text(v.buyQty()) + " + " + FreeQtyRules.text(v.freeQty());
    }

    private static Map<String, Object> snapshot(FreeQtyTerms v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("itemId", v.itemId().toString());
        m.put("appliesTo", v.appliesTo().name());
        m.put("buyQty", FreeQtyRules.text(v.buyQty()));
        m.put("freeQty", FreeQtyRules.text(v.freeQty()));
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
                "This medicine already has an active scheme for the same use on some of these dates. Change the "
                        + "dates or switch the other scheme off first.");
    }
}
