package com.setupsworks.marunthagam.modules.taxation.service;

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
import com.setupsworks.marunthagam.modules.taxation.repository.HsnRateStore;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRateStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * HSN to GST rate mapping (/gst/settings, GST-09). Needs {@code taxation.settings.manage}. Rules (this task's own,
 * Prakalya to confirm): an HSN is 4, 6 or 8 digits (free digits, there is no HSN master yet); a mapping points at one
 * of the tenant's rates and starts inside that rate's period; one HSN has at most one mapping on any day; a saved
 * mapping is never edited, only its end date can change (end it and add a new one for a rate change); no delete.
 */
@Service
public class HsnRateService {

    private static final String MANAGE = TaxRateService.MANAGE;

    private final HsnRateStore store;
    private final TaxRateStore rates;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;

    HsnRateService(HsnRateStore store, TaxRateStore rates, PermissionChecker permissions, AuditRecorder audit,
            Clock clock, ApprovalGate approvals) {
        this.approvals = approvals;
        this.store = store;
        this.rates = rates;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record HsnRate(UUID id, String hsn, UUID taxRateId, String rate, String cess, LocalDate validFrom,
            LocalDate validTo, Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record HsnRatePage(List<HsnRate> items, int page, int size, long totalItems, int totalPages) {
    }

    public record NewMapping(String hsn, UUID taxRateId, LocalDate validFrom, LocalDate validTo) {
    }

    @Transactional(readOnly = true)
    public HsnRatePage list(String q, UUID taxRateId, Boolean active, int page, int size) {
        permissions.require(MANAGE);
        long offset = (long) page * size;
        String digits = q == null || q.isBlank() ? null : q.trim();
        HsnRateStore.Page rows = store.page(TenantContext.requireTenantId(), digits, taxRateId, active,
                LocalDate.now(clock), (int) Math.min(offset, Integer.MAX_VALUE), size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new HsnRatePage(rows.rows().stream().map(HsnRateService::view).toList(), page, size, rows.total(),
                totalPages);
    }

    @Transactional
    public HsnRate create(NewMapping c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String hsn = TaxRules.hsn(c.hsn());
        TaxRules.period(c.validFrom(), c.validTo());
        TaxRateStore.Row rate = rates.find(tenantId, c.taxRateId(), false).orElseThrow(
                () -> new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_RATE_NOT_FOUND", "Choose one of your tax rates.")
                        .setProperty("field", "taxRateId"));
        if (!TaxRules.covers(rate.validFrom(), rate.validTo(), c.validFrom())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TAX_RATE_PERIOD_MISMATCH",
                    "This rate applies from " + rate.validFrom()
                            + (rate.validTo() == null ? "" : " to " + rate.validTo())
                            + ". Start the HSN rate inside that period.").setProperty("field", "validFrom");
        }
        if (store.startTaken(tenantId, hsn, c.validFrom()) || store.overlaps(tenantId, hsn, c.validFrom(), c.validTo(), null)) {
            throw overlap();
        }
        approvals.requireSecondPerson("SETTING_TAX", "HSN|" + hsn + "|" + c.taxRateId() + "|" + c.validFrom() + "|" + c.validTo(),
                "Set HSN " + hsn + " to " + TaxRules.show(rate.rate()) + "%, cess " + TaxRules.show(rate.cess()) + "%, from " + c.validFrom() + (c.validTo() == null ? "" : " to " + c.validTo()));
        UUID id;
        try {
            id = store.insert(tenantId, hsn, c.taxRateId(), c.validFrom(), c.validTo(),
                    TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw overlap(); // another save took it between the check and the insert
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("hsn", hsn);
        after.put("rate", TaxRules.show(rate.rate()));
        after.put("cess", TaxRules.show(rate.cess()));
        after.put("validFrom", c.validFrom().toString());
        after.put("validTo", c.validTo() == null ? null : c.validTo().toString());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.HSN_TAX, id,
                "Set HSN " + hsn + " to " + TaxRules.show(rate.rate()) + "% from " + c.validFrom()).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(HsnRateService::notFound));
    }

    @Transactional
    public HsnRate endDate(UUID id, LocalDate validTo, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        HsnRateStore.Row current = store.find(tenantId, id, true).orElseThrow(HsnRateService::notFound);
        if (current.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (validTo.equals(current.validTo())) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        TaxRules.period(current.validFrom(), validTo);
        if (store.overlaps(tenantId, current.hsn(), current.validFrom(), validTo, id)) {
            throw overlap();
        }
        approvals.requireSecondPerson("SETTING_TAX", "HSN_END|" + id + "|" + version + "|" + validTo, "End HSN " + current.hsn() + " rate on " + validTo);
        store.updateValidTo(tenantId, id, validTo, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.HSN_TAX, id,
                "Ended HSN " + current.hsn() + " rate on " + validTo)
                .before(Map.of("validTo", String.valueOf(current.validTo()))).after(Map.of("validTo", validTo.toString())));
        return view(store.find(tenantId, id, false).orElseThrow(HsnRateService::notFound));
    }

    private static HsnRate view(HsnRateStore.Row r) {
        return new HsnRate(r.id(), r.hsn(), r.taxRateId(), TaxRules.show(r.rate()), TaxRules.show(r.cess()),
                r.validFrom(), r.validTo(), r.updatedAt(), r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "TAX_HSN_RATE_NOT_FOUND", "This HSN rate doesn't exist.");
    }

    private static MarunthagamException overlap() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TAX_HSN_OVERLAP",
                "This HSN already has a rate in part of this period. End the earlier one first.");
    }
}
