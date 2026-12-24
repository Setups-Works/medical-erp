package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRateStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tenant's GST rate master (/gst/settings, GST-09). Needs {@code taxation.settings.manage}. No rate is added for a
 * business: presets only fill the form, and the business saves what applies. Rules (this task's own, Prakalya to confirm): a saved rate is never edited, only its
 * end date can be set or changed (end it and add a new row for a change); no delete; two rows with the same rate and
 * cess never overlap; an end date can't move before the start of an HSN mapping that uses the rate.
 */
@Service
public class TaxRateService {

    public static final String MANAGE = "taxation.settings.manage";

    private final TaxRateStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;

    TaxRateService(TaxRateStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock, ApprovalGate approvals) {
        this.approvals = approvals;
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Percentages are strings ("7.50") so no client rounds them; {@code inUse} = HSN mappings using the rate. */
    public record TaxRate(UUID id, String rate, String cess, LocalDate validFrom, LocalDate validTo, long inUse,
            Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record TaxRatePage(List<TaxRate> items, int page, int size, long totalItems, int totalPages) {
    }

    public record NewRate(String rate, String cess, LocalDate validFrom, LocalDate validTo) {
    }

    /** A rate the screen can fill the add form with; nothing is saved until the person saves it. */
    public record TaxRatePreset(String code, String label, String note, String rate, String cess, LocalDate validFrom,
            String sourceUrl) {
    }

    public record TaxRatePresets(List<TaxRatePreset> items) {
    }

    @Transactional(readOnly = true)
    public TaxRatePresets presets() {
        permissions.require(MANAGE);
        return new TaxRatePresets(store.presets().stream().map(p -> new TaxRatePreset(p.code(), p.label(), p.note(),
                TaxRules.show(p.rate()), TaxRules.show(p.cess()), p.validFrom(), p.sourceUrl())).toList());
    }

    @Transactional(readOnly = true)
    public TaxRatePage list(Boolean active, int page, int size) {
        permissions.require(MANAGE);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        TaxRateStore.Page rows = store.page(TenantContext.requireTenantId(), active, LocalDate.now(clock),
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new TaxRatePage(rows.rows().stream().map(TaxRateService::view).toList(), page, size, rows.total(),
                totalPages);
    }

    @Transactional
    public TaxRate create(NewRate c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        BigDecimal rate = TaxRules.percent("rate", c.rate());
        BigDecimal cess = TaxRules.percent("cess", c.cess() == null ? "0" : c.cess());
        TaxRules.period(c.validFrom(), c.validTo());
        if (store.startTaken(tenantId, rate, cess, c.validFrom())) {
            throw duplicate();
        }
        if (store.overlaps(tenantId, rate, cess, c.validFrom(), c.validTo(), null)) {
            throw overlap();
        }
        approvals.requireSecondPerson("SETTING_TAX", "RATE|" + TaxRules.show(rate) + "|" + TaxRules.show(cess) + "|" + c.validFrom() + "|" + c.validTo(),
                "Add tax rate " + TaxRules.show(rate) + "%, cess " + TaxRules.show(cess) + "%, from " + c.validFrom() + (c.validTo() == null ? "" : " to " + c.validTo()));
        UUID id;
        try {
            id = store.insert(tenantId, rate, cess, c.validFrom(), c.validTo(), TenantContext.userId().orElse(null),
                    clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate(); // another save took it between the check and the insert
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("rate", TaxRules.show(rate));
        after.put("cess", TaxRules.show(cess));
        after.put("validFrom", c.validFrom().toString());
        after.put("validTo", c.validTo() == null ? null : c.validTo().toString());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.TAX_RATE, id,
                "Added tax rate " + TaxRules.show(rate) + "% from " + c.validFrom()).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(TaxRateService::notFound));
    }

    @Transactional
    public TaxRate endDate(UUID id, LocalDate validTo, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        TaxRateStore.Row current = store.find(tenantId, id, true).orElseThrow(TaxRateService::notFound);
        if (current.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (validTo.equals(current.validTo())) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        TaxRules.period(current.validFrom(), validTo);
        if (store.overlaps(tenantId, current.rate(), current.cess(), current.validFrom(), validTo, id)) {
            throw overlap();
        }
        LocalDate latest = store.latestMappingStart(tenantId, id).orElse(null);
        if (latest != null && validTo.isBefore(latest)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TAX_RATE_PERIOD_MISMATCH",
                    "An HSN rate using this rate starts on " + latest + ". End that one first, or pick a later date.")
                    .setProperty("field", "validTo");
        }
        approvals.requireSecondPerson("SETTING_TAX", "RATE_END|" + id + "|" + version + "|" + validTo, "End tax rate " + TaxRules.show(current.rate()) + "% on " + validTo);
        store.updateValidTo(tenantId, id, validTo, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TAX_RATE, id,
                "Ended tax rate " + TaxRules.show(current.rate()) + "% on " + validTo)
                .before(Map.of("validTo", String.valueOf(current.validTo()))).after(Map.of("validTo", validTo.toString())));
        return view(store.find(tenantId, id, false).orElseThrow(TaxRateService::notFound));
    }

    private static TaxRate view(TaxRateStore.Row r) {
        return new TaxRate(r.id(), TaxRules.show(r.rate()), TaxRules.show(r.cess()), r.validFrom(), r.validTo(),
                r.inUse(), r.updatedAt(), r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "TAX_RATE_NOT_FOUND", "This tax rate doesn't exist.");
    }

    private static MarunthagamException duplicate() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TAX_RATE_DUPLICATE",
                "This rate and cess already start on that date.");
    }

    private static MarunthagamException overlap() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TAX_RATE_OVERLAP",
                "The same rate and cess already apply in part of this period. End the earlier one first.");
    }
}
