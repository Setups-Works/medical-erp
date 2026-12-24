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
import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyRules;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeState;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeUse;
import com.setupsworks.marunthagam.modules.pricing.repository.FreeQtySchemeStore;
import com.setupsworks.marunthagam.modules.pricing.repository.FreeQtySchemeStore.Row;
import com.setupsworks.marunthagam.modules.pricing.repository.FreeQtySchemeStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Free-quantity schemes (/wholesale/free-quantity, PRC-04): "buy 10, get 1 free" per medicine, for sales, purchases or
 * both, between two dates. Reading needs {@code pricing.scheme.view}, adding and changing {@code pricing.scheme.manage};
 * the tenant comes from the token. Rules are the builder's (Hub #1126, Prakalya to confirm), see {@link FreeQtyRules}:
 * the medicine of a scheme is fixed once saved (another medicine is another scheme); a new scheme needs an active,
 * not discontinued medicine; changes need the current version (If-Match); a scheme is switched off, never deleted, so
 * the history stays; two active schemes of one medicine may not overlap in use and dates (checked here for a friendly
 * answer and by a database trigger for concurrent saves).
 */
@Service
public class FreeQtySchemeService {

    public static final String VIEW = "pricing.scheme.view";
    public static final String MANAGE = "pricing.scheme.manage";

    static final int MIN_SEARCH = 2;

    /** "Today" for a scheme's dates is the pharmacy's calendar day, not UTC's. */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    /** SQLSTATE the overlap trigger raises. */
    private static final String EXCLUSION_VIOLATION = "23P01";

    private final FreeQtySchemeStore store;
    private final CatalogFacade catalog;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    FreeQtySchemeService(FreeQtySchemeStore store, CatalogFacade catalog, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.catalog = catalog;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Quantities are exact decimal text with 3 decimals ("10.000"), never JSON numbers. */
    public record FreeQtyScheme(UUID id, UUID itemId, String itemCode, String itemName, SchemeUse appliesTo,
            String buyQty, String freeQty, LocalDate validFrom, LocalDate validTo, boolean active, SchemeState state,
            String notes, long version, Instant updatedAt) {
    }

    public record FreeQtySchemePage(List<FreeQtyScheme> items, int page, int size, long totalItems, int totalPages) {
    }

    /** What a save asks for (already shape-checked by Bean Validation). {@code itemId} is ignored on a change. */
    public record SchemeInput(UUID itemId, SchemeUse appliesTo, String buyQty, String freeQty, LocalDate validFrom,
            LocalDate validTo, Boolean active, String notes) {
    }

    @Transactional(readOnly = true)
    public FreeQtySchemePage list(String q, SchemeUse use, SchemeState state, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = search(q);
        LocalDate today = today();
        long total = store.count(tenantId, search, use, state, today);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<FreeQtyScheme> rows = offset >= total ? List.of()
                : store.page(tenantId, search, use, state, today, (int) offset, size).stream()
                        .map(r -> view(r, today)).toList();
        return new FreeQtySchemePage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public FreeQtyScheme get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return view(find(tenantId, id), today());
    }

    @Transactional
    public FreeQtyScheme create(SchemeInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        ItemRef item = catalog.findItem(in.itemId()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRICING_ITEM_NOT_FOUND", "This medicine doesn't exist.").setProperty("field", "itemId"));
        if (!item.active() || item.discontinued()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PRICING_ITEM_INACTIVE",
                    "This medicine is not active, so it can't get a new scheme.").setProperty("field", "itemId");
        }
        Values v = values(in.itemId(), in, true);
        checkOverlap(tenantId, null, v);
        UUID id;
        try {
            id = store.insert(tenantId, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DataIntegrityViolationException e) {
            throw translate(e);
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FREE_QTY_SCHEME, id,
                "Free-quantity scheme " + label(v) + " for " + item.name()).after(snapshot(v)));
        return view(find(tenantId, id), today());
    }

    @Transactional
    public FreeQtyScheme update(UUID id, String ifMatch, SchemeInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row current = find(tenantId, id);
        if (Versions.fromIfMatch(ifMatch) != current.version()) {
            throw conflict();
        }
        Values before = new Values(current.itemId(), current.appliesTo(), current.buyQty(), current.freeQty(),
                current.validFrom(), current.validTo(), current.active(), current.notes());
        Values after = values(current.itemId(), in, current.active());
        if (same(before, after)) {
            return view(current, today()); // nothing changed: no new version, no audit entry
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
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FREE_QTY_SCHEME, id,
                "Free-quantity scheme for " + current.itemName() + " " + what).before(snapshot(before))
                .after(snapshot(after)));
        return view(find(tenantId, id), today());
    }

    // ---------------------------------------------------------------- rules

    private Values values(UUID itemId, SchemeInput in, boolean activeDefault) {
        BigDecimal buy = FreeQtyRules.quantity(in.buyQty());
        if (buy == null) {
            throw invalid("PRICING_QTY_INVALID", FreeQtyRules.QTY_MESSAGE, "buyQty");
        }
        BigDecimal free = FreeQtyRules.quantity(in.freeQty());
        if (free == null) {
            throw invalid("PRICING_QTY_INVALID", FreeQtyRules.QTY_MESSAGE, "freeQty");
        }
        if (in.validTo() != null && in.validTo().isBefore(in.validFrom())) {
            throw invalid("PRICING_DATES_INVALID", "The last day can't be before the first day.", "validTo");
        }
        String notes = in.notes() == null || in.notes().isBlank() ? null : in.notes().trim();
        boolean active = in.active() == null ? activeDefault : in.active();
        return new Values(itemId, in.appliesTo(), buy, free, in.validFrom(), in.validTo(), active, notes);
    }

    /** The friendly check; the trigger repeats it under a lock for two saves at the same moment. */
    private void checkOverlap(UUID tenantId, UUID exceptId, Values v) {
        if (!v.active()) {
            return;
        }
        for (Row other : store.activeOfItem(tenantId, v.itemId(), exceptId)) {
            if (other.appliesTo().overlaps(v.appliesTo())
                    && FreeQtyRules.datesOverlap(v.validFrom(), v.validTo(), other.validFrom(), other.validTo())) {
                throw overlap().setProperty("otherSchemeId", other.id());
            }
        }
    }

    private static boolean same(Values a, Values b) {
        return a.appliesTo() == b.appliesTo() && a.buyQty().compareTo(b.buyQty()) == 0
                && a.freeQty().compareTo(b.freeQty()) == 0 && a.validFrom().equals(b.validFrom())
                && Objects.equals(a.validTo(), b.validTo()) && a.active() == b.active()
                && Objects.equals(a.notes(), b.notes());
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

    private static FreeQtyScheme view(Row r, LocalDate today) {
        return new FreeQtyScheme(r.id(), r.itemId(), r.itemCode(), r.itemName(), r.appliesTo(),
                r.buyQty().setScale(FreeQtyRules.QTY_SCALE).toPlainString(),
                r.freeQty().setScale(FreeQtyRules.QTY_SCALE).toPlainString(), r.validFrom(), r.validTo(), r.active(),
                FreeQtyRules.state(r.active(), r.validFrom(), r.validTo(), today), r.notes(), r.version(),
                r.updatedAt());
    }

    private static String label(Values v) {
        return FreeQtyRules.text(v.buyQty()) + " + " + FreeQtyRules.text(v.freeQty());
    }

    private static Map<String, Object> snapshot(Values v) {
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

    private static MarunthagamException invalid(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }

    private static MarunthagamException overlap() {
        return new MarunthagamException(HttpStatus.CONFLICT, "PRICING_SCHEME_OVERLAP",
                "This medicine already has an active scheme for the same use on some of these dates. Change the "
                        + "dates or switch the other scheme off first.");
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
