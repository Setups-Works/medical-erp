package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeRules;
import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeStatus;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnRateStore;
import com.setupsworks.marunthagam.modules.taxation.repository.RateChangeStore;
import com.setupsworks.marunthagam.modules.taxation.repository.RateChangeStore.Current;
import com.setupsworks.marunthagam.modules.taxation.repository.RateChangeStore.Impact;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRateStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GST rate changes (/gst/rate-changes, GST-15): change the rate of several HSN codes from one date, with a before /
 * after impact report. Needs {@code taxation.settings.manage} (OWNER, ACCOUNTANT), like the GST settings it changes.
 *
 * <p>Applying ends each HSN's row in force on the change date the day before, and adds a new open-ended row at the new
 * rate; the change and its lines (with the impact snapshot) are saved in the same transaction. Builder's rules, R-50
 * not confirmed (Hub #1128): see {@link RateChangeRules}. Drafts and open orders are NOT re-priced and no MRP is
 * changed: the report only counts the medicines, stock and open orders to check.
 */
@Service
public class RateChangeService {

    private static final String MANAGE = TaxRateService.MANAGE;

    private final RateChangeStore store;
    private final HsnRateStore hsnRates;
    private final TaxRateStore rates;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;

    RateChangeService(RateChangeStore store, HsnRateStore hsnRates, TaxRateStore rates, PermissionChecker permissions,
            AuditRecorder audit, Clock clock, ApprovalGate approvals) {
        this.approvals = approvals;
        this.store = store;
        this.hsnRates = hsnRates;
        this.rates = rates;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record ChangeInput(List<String> hsns, UUID taxRateId, LocalDate effectiveFrom, String notes) {
    }

    /** One HSN of a preview or a saved change. Amounts are decimal text (4 places); rates 2 places. */
    public record RateChangeLine(String hsn, RateChangeStatus status, String oldRate, String oldCess,
            long medicineCount, long batchCount, String stockQty, String stockValue, long openOrderCount) {
    }

    public record RateChangeTotals(long medicineCount, long batchCount, String stockQty, String stockValue,
            long openOrderCount) {
    }

    public record RateChangePreview(LocalDate effectiveFrom, UUID taxRateId, String rate, String cess,
            boolean applicable, List<RateChangeLine> lines, RateChangeTotals totals) {
    }

    public record RateChange(UUID id, LocalDate effectiveFrom, UUID taxRateId, String rate, String cess, int hsnCount,
            String notes, Instant createdAt, String createdByName, List<RateChangeLine> lines, RateChangeTotals totals) {
    }

    public record RateChangeSummary(UUID id, LocalDate effectiveFrom, String rate, String cess, int hsnCount,
            String notes, Instant createdAt, String createdByName) {
    }

    public record RateChangePage(List<RateChangeSummary> items, int page, int size, long totalItems, int totalPages) {
    }

    private record Checked(UUID tenantId, List<String> hsns, TaxRateStore.Row rate, LocalDate from) {
    }

    @Transactional(readOnly = true)
    public RateChangePreview preview(ChangeInput in) {
        permissions.require(MANAGE);
        Checked c = check(in);
        Map<String, Impact> impact = store.impact(c.tenantId(), c.hsns());
        List<RateChangeLine> lines = new ArrayList<>();
        for (String hsn : c.hsns()) {
            Optional<Current> current = store.current(c.tenantId(), hsn, c.from(), false);
            lines.add(line(hsn, status(c, hsn, current), current, impact.get(hsn)));
        }
        return new RateChangePreview(c.from(), c.rate().id(), TaxRules.show(c.rate().rate()),
                TaxRules.show(c.rate().cess()), lines.stream().allMatch(l -> l.status().applicable()), lines,
                totals(store.totals(c.tenantId(), c.hsns())));
    }

    @Transactional
    public RateChange apply(ChangeInput in) {
        permissions.require(MANAGE);
        Checked c = check(in);
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        // Same order for every caller, so two changes sharing HSNs can't deadlock on the locks.
        List<String> sorted = c.hsns().stream().sorted().toList();
        sorted.forEach(h -> store.lock(c.tenantId(), h));

        List<String> refused = new ArrayList<>();
        Map<String, Optional<Current>> currents = new LinkedHashMap<>();
        for (String hsn : sorted) {
            Optional<Current> current = store.current(c.tenantId(), hsn, c.from(), true);
            currents.put(hsn, current);
            if (!status(c, hsn, current).applicable()) {
                refused.add(hsn);
            }
        }
        if (!refused.isEmpty()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TAX_CHANGE_NOT_APPLICABLE",
                    "Some HSN codes can't take this change: " + String.join(", ", refused)
                            + ". Remove them, or end their later rate first.").setProperty("hsns", refused);
        }

        approvals.requireSecondPerson("SETTING_TAX", "CHANGE|" + c.rate().id() + "|" + c.from() + "|" + sorted,
                "GST rate change of " + sorted.size() + " HSN to " + TaxRules.show(c.rate().rate()) + "% from " + c.from() + ": " + String.join(", ", sorted));
        Map<String, Impact> impact = store.impact(c.tenantId(), sorted);
        UUID changeId = store.insertChange(c.tenantId(), c.from(), c.rate().id(), c.rate().rate(), c.rate().cess(),
                sorted.size(), notes(in.notes()), userId, now);
        String newRate = TaxRules.show(c.rate().rate());
        LocalDate dayBefore = c.from().minusDays(1);
        for (String hsn : sorted) {
            Current old = currents.get(hsn).orElse(null);
            if (old != null) {
                hsnRates.updateValidTo(c.tenantId(), old.id(), dayBefore, userId, now);
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.HSN_TAX, old.id(),
                        "Ended HSN " + hsn + " rate on " + dayBefore + " (GST rate change)")
                        .before(Map.of("validTo", String.valueOf(old.validTo())))
                        .after(Map.of("validTo", dayBefore.toString())));
            }
            UUID newId;
            try {
                newId = hsnRates.insert(c.tenantId(), hsn, c.rate().id(), c.from(), null, userId, now);
            } catch (DuplicateKeyException e) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "TAX_HSN_OVERLAP",
                        "HSN " + hsn + " already has a rate from this date. Reload and try again.");
            }
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("hsn", hsn);
            after.put("rate", newRate);
            after.put("cess", TaxRules.show(c.rate().cess()));
            after.put("validFrom", c.from().toString());
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.HSN_TAX, newId,
                    "Set HSN " + hsn + " to " + newRate + "% from " + c.from() + " (GST rate change)").after(after));
            store.insertLine(c.tenantId(), changeId, new RateChangeStore.NewLine(hsn, old == null ? null : old.id(),
                    old == null ? null : old.rate(), old == null ? null : old.cess(), newId, impact.get(hsn)), userId,
                    now);
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("effectiveFrom", c.from().toString());
        after.put("rate", newRate);
        after.put("cess", TaxRules.show(c.rate().cess()));
        after.put("hsns", sorted);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GST_RATE_CHANGE, changeId,
                "GST rate change: " + sorted.size() + " HSN code" + (sorted.size() == 1 ? "" : "s") + " to " + newRate
                        + "% from " + c.from()).after(after));
        return get(changeId);
    }

    @Transactional(readOnly = true)
    public RateChangePage list(String hsn, int page, int size) {
        permissions.require(MANAGE);
        String digits = hsn == null || hsn.isBlank() ? null : hsn.trim();
        long offset = (long) page * size;
        RateChangeStore.Page rows = store.page(TenantContext.requireTenantId(), digits,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new RateChangePage(rows.rows().stream().map(r -> new RateChangeSummary(r.id(), r.effectiveFrom(),
                TaxRules.show(r.rate()), TaxRules.show(r.cess()), r.hsnCount(), r.notes(), r.createdAt(),
                r.createdByName())).toList(), page, size, rows.total(), totalPages);
    }

    @Transactional(readOnly = true)
    public RateChange get(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        RateChangeStore.ChangeRow r = store.find(tenantId, id).orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "TAX_CHANGE_NOT_FOUND", "This GST rate change doesn't exist."));
        List<RateChangeLine> lines = store.lines(tenantId, id).stream().map(l -> new RateChangeLine(l.hsn(),
                l.oldRate() == null ? RateChangeStatus.NEW : RateChangeStatus.CHANGE,
                l.oldRate() == null ? null : TaxRules.show(l.oldRate()),
                l.oldCess() == null ? null : TaxRules.show(l.oldCess()), l.medicineCount(), l.batchCount(),
                RateChangeRules.amount(l.stockQty()), RateChangeRules.amount(l.stockValue()), l.openOrderCount()))
                .toList();
        // The saved totals add the lines up (each line is a snapshot); a medicine under two of the HSNs counts twice.
        RateChangeTotals totals = new RateChangeTotals(lines.stream().mapToLong(RateChangeLine::medicineCount).sum(),
                lines.stream().mapToLong(RateChangeLine::batchCount).sum(),
                RateChangeRules.amount(lines.stream().map(l -> new BigDecimal(l.stockQty())).reduce(BigDecimal.ZERO, BigDecimal::add)),
                RateChangeRules.amount(lines.stream().map(l -> new BigDecimal(l.stockValue())).reduce(BigDecimal.ZERO, BigDecimal::add)),
                lines.stream().mapToLong(RateChangeLine::openOrderCount).sum());
        return new RateChange(r.id(), r.effectiveFrom(), r.taxRateId(), TaxRules.show(r.rate()), TaxRules.show(r.cess()),
                r.hsnCount(), r.notes(), r.createdAt(), r.createdByName(), lines, totals);
    }

    /** Field and rate rules shared by preview and apply. */
    private Checked check(ChangeInput in) {
        UUID tenantId = TenantContext.requireTenantId();
        List<String> hsns = in.hsns().stream().map(TaxRules::hsn).toList();
        String dup = RateChangeRules.firstDuplicate(hsns);
        if (dup != null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_CHANGE_HSN_DUPLICATE",
                    "HSN " + dup + " is in the list twice. Keep it once.").setProperty("field", "hsns");
        }
        if (hsns.isEmpty() || hsns.size() > RateChangeRules.MAX_HSNS) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_CHANGE_HSN_COUNT",
                    "Choose 1 to " + RateChangeRules.MAX_HSNS + " HSN codes.").setProperty("field", "hsns");
        }
        LocalDate today = RateChangeRules.today(clock);
        if (in.effectiveFrom().isBefore(today)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_CHANGE_DATE_PAST",
                    "The change date can't be in the past.").setProperty("field", "effectiveFrom");
        }
        if (in.notes() != null && in.notes().trim().length() > RateChangeRules.NOTES_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "Keep notes to " + RateChangeRules.NOTES_MAX + " characters.").setProperty("field", "notes");
        }
        TaxRateStore.Row rate = rates.find(tenantId, in.taxRateId(), false).orElseThrow(
                () -> new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_RATE_NOT_FOUND", "Choose one of your tax rates.")
                        .setProperty("field", "taxRateId"));
        if (!TaxRules.covers(rate.validFrom(), rate.validTo(), in.effectiveFrom())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TAX_RATE_PERIOD_MISMATCH",
                    "This rate applies from " + rate.validFrom()
                            + (rate.validTo() == null ? "" : " to " + rate.validTo())
                            + ". Pick a change date inside that period.").setProperty("field", "effectiveFrom");
        }
        return new Checked(tenantId, hsns, rate, in.effectiveFrom());
    }

    private RateChangeStatus status(Checked c, String hsn, Optional<Current> current) {
        // A row starting on the change date itself is "later": ending it the day before would be before its start.
        boolean later = store.startsOnOrAfter(c.tenantId(), hsn, c.from());
        return RateChangeRules.status(current.map(Current::rate).orElse(null), current.map(Current::cess).orElse(null),
                later, c.rate().rate(), c.rate().cess());
    }

    private static RateChangeLine line(String hsn, RateChangeStatus status, Optional<Current> current, Impact i) {
        return new RateChangeLine(hsn, status, current.map(x -> TaxRules.show(x.rate())).orElse(null),
                current.map(x -> TaxRules.show(x.cess())).orElse(null), i == null ? 0 : i.medicineCount(),
                i == null ? 0 : i.batchCount(), RateChangeRules.amount(i == null ? null : i.stockQty()),
                RateChangeRules.amount(i == null ? null : i.stockValue()), i == null ? 0 : i.openOrderCount());
    }

    private static RateChangeTotals totals(Impact t) {
        return new RateChangeTotals(t.medicineCount(), t.batchCount(), RateChangeRules.amount(t.stockQty()),
                RateChangeRules.amount(t.stockValue()), t.openOrderCount());
    }

    private static String notes(String notes) {
        return notes == null || notes.isBlank() ? null : notes.trim();
    }
}
