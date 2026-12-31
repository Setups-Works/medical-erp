package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.domain.HsnTax;
import com.setupsworks.marunthagam.modules.taxation.domain.RateChange;
import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeLine;
import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeRules;
import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeStatus;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRate;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;
import com.setupsworks.marunthagam.modules.taxation.dto.request.RateChangeRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RateChangeLineResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RateChangePageResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RateChangePreviewResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RateChangeResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RateChangeTotalsResponse;
import com.setupsworks.marunthagam.modules.taxation.mapper.RateChangeMapper;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnTaxRepository;
import com.setupsworks.marunthagam.modules.taxation.repository.RateChangeLineRepository;
import com.setupsworks.marunthagam.modules.taxation.repository.RateChangeRepository;
import com.setupsworks.marunthagam.modules.taxation.repository.RateChangeRepository.Impact;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRateRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GST rate changes (/gst/rate-changes, GST-15): change the rate of several HSN codes from one date, with a before /
 * after impact report. The controller checks the permission.
 *
 * <p>Applying ends each HSN's row in force on the change date the day before, and adds a new open-ended row at the new
 * rate; the change and its lines (with the impact snapshot) are saved in the same transaction. Builder's rules, R-50
 * not confirmed (Hub #1128): see {@link RateChangeRules}. Drafts and open orders are NOT re-priced and no MRP is
 * changed: the report only counts the medicines, stock and open orders to check.
 */
@Service
public class RateChangeService {

    private static final String START_KEY = "uq_hsn_tax_start";

    private final RateChangeRepository changes;
    private final RateChangeLineRepository changeLines;
    private final HsnTaxRepository codes;
    private final TaxRateRepository rates;
    private final RateChangeMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;

    RateChangeService(RateChangeRepository changes, RateChangeLineRepository changeLines, HsnTaxRepository codes,
            TaxRateRepository rates, RateChangeMapper mapper, AuditRecorder audit, Clock clock, ApprovalGate approvals) {
        this.changes = changes;
        this.changeLines = changeLines;
        this.codes = codes;
        this.rates = rates;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
        this.approvals = approvals;
    }

    private record Checked(UUID tenantId, List<String> hsns, TaxRate rate, LocalDate from) {
    }

    @Transactional(readOnly = true)
    public RateChangePreviewResponse preview(RateChangeRequest in) {
        Checked c = check(in);
        Map<String, Impact> impact = impact(c.tenantId(), c.hsns());
        List<RateChangeLineResponse> lines = new ArrayList<>();
        for (String hsn : c.hsns()) {
            Optional<HsnTax> current = codes.findInForce(c.tenantId(), hsn, c.from());
            lines.add(line(hsn, status(c, hsn, current), current, impact.get(hsn)));
        }
        return new RateChangePreviewResponse(c.from(), c.rate().getId(), TaxRules.show(c.rate().getRate()),
                TaxRules.show(c.rate().getCess()), lines.stream().allMatch(l -> l.status().applicable()), lines,
                mapper.toTotals(changes.totals(c.tenantId(), String.join(",", c.hsns()))));
    }

    @Transactional
    public RateChangeResponse apply(RateChangeRequest in) {
        Checked c = check(in);
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        // Same order for every caller, so two changes sharing HSNs can't deadlock on the locks.
        List<String> sorted = c.hsns().stream().sorted().toList();
        sorted.forEach(h -> codes.lock("hsn_tax:" + c.tenantId() + ":" + h));

        List<String> refused = new ArrayList<>();
        Map<String, Optional<HsnTax>> currents = new LinkedHashMap<>();
        for (String hsn : sorted) {
            Optional<HsnTax> current = codes.findInForceForUpdate(c.tenantId(), hsn, c.from());
            currents.put(hsn, current);
            if (!status(c, hsn, current).applicable()) {
                refused.add(hsn);
            }
        }
        if (!refused.isEmpty()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "TAX_CHANGE_NOT_APPLICABLE",
                    "Some HSN codes can't take this change: " + String.join(", ", refused)
                            + ". Remove them, or end their later rate first.").setProperty("hsns", refused);
        }

        approvals.requireSecondPerson("SETTING_TAX", "CHANGE|" + c.rate().getId() + "|" + c.from() + "|" + sorted,
                "GST rate change of " + sorted.size() + " HSN to " + TaxRules.show(c.rate().getRate()) + "% from " + c.from() + ": " + String.join(", ", sorted));
        Map<String, Impact> impact = impact(c.tenantId(), sorted);
        RateChange change = changes.saveAndFlush(new RateChange(c.rate(), c.from(), sorted.size(), notes(in.notes()), userId, now));
        String newRate = TaxRules.show(c.rate().getRate());
        LocalDate dayBefore = c.from().minusDays(1);
        for (String hsn : sorted) {
            HsnTax old = currents.get(hsn).orElse(null);
            if (old != null) {
                LocalDate before = old.getValidTo();
                old.endOn(dayBefore, userId, now);
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.HSN_TAX, old.getId(),
                        "Ended HSN " + hsn + " rate on " + dayBefore + " (GST rate change)")
                        .before(Map.of("validTo", String.valueOf(before)))
                        .after(Map.of("validTo", dayBefore.toString())));
            }
            HsnTax added;
            try {
                codes.flush();
                added = codes.saveAndFlush(new HsnTax(c.rate(), hsn, c.from(), null, userId, now));
            } catch (DataIntegrityViolationException e) {
                if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(START_KEY)) {
                    throw new MarunthagamException(ErrorKind.CONFLICT, "TAX_HSN_OVERLAP",
                            "HSN " + hsn + " already has a rate from this date. Reload and try again.");
                }
                throw e;
            }
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("hsn", hsn);
            after.put("rate", newRate);
            after.put("cess", TaxRules.show(c.rate().getCess()));
            after.put("validFrom", c.from().toString());
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.HSN_TAX, added.getId(),
                    "Set HSN " + hsn + " to " + newRate + "% from " + c.from() + " (GST rate change)").after(after));
            changeLines.save(new RateChangeLine(change, old, added, facts(impact.get(hsn)), userId, now));
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("effectiveFrom", c.from().toString());
        after.put("rate", newRate);
        after.put("cess", TaxRules.show(c.rate().getCess()));
        after.put("hsns", sorted);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GST_RATE_CHANGE, change.getId(),
                "GST rate change: " + sorted.size() + " HSN code" + (sorted.size() == 1 ? "" : "s") + " to " + newRate
                        + "% from " + c.from()).after(after));
        changeLines.flush();
        return get(change.getId());
    }

    @Transactional(readOnly = true)
    public RateChangePageResponse list(String hsn, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String digits = "%" + (hsn == null ? "" : hsn.trim()) + "%";
        long total = changes.countMatching(tenantId, digits);
        List<RateChange> found = changes.findMatching(tenantId, digits, Paging.at(page, size));
        Map<UUID, String> people = people(tenantId, found);
        return new RateChangePageResponse(found.stream().map(c -> mapper.toSummary(c, people.get(c.getCreatedBy()))).toList(),
                page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public RateChangeResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        RateChange change = changes.findByTenantIdAndId(tenantId, id).orElseThrow(
                () -> new MarunthagamException(ErrorKind.NOT_FOUND, "TAX_CHANGE_NOT_FOUND", "This GST rate change doesn't exist."));
        List<RateChangeLineResponse> lines = changeLines.findOfChange(tenantId, id).stream().map(mapper::toLine).toList();
        // The saved totals add the lines up (each line is a snapshot); a medicine under two of the HSNs counts twice.
        RateChangeTotalsResponse totals = new RateChangeTotalsResponse(lines.stream().mapToLong(RateChangeLineResponse::medicineCount).sum(),
                lines.stream().mapToLong(RateChangeLineResponse::batchCount).sum(),
                RateChangeRules.amount(lines.stream().map(l -> new BigDecimal(l.stockQty())).reduce(BigDecimal.ZERO, BigDecimal::add)),
                RateChangeRules.amount(lines.stream().map(l -> new BigDecimal(l.stockValue())).reduce(BigDecimal.ZERO, BigDecimal::add)),
                lines.stream().mapToLong(RateChangeLineResponse::openOrderCount).sum());
        return mapper.toResponse(change, people(tenantId, List.of(change)).get(change.getCreatedBy()), lines, totals);
    }

    /** Field and rate rules shared by preview and apply. */
    private Checked check(RateChangeRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        List<String> hsns = in.hsns().stream().map(TaxRules::hsn).toList();
        String dup = RateChangeRules.firstDuplicate(hsns);
        if (dup != null) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAX_CHANGE_HSN_DUPLICATE",
                    "HSN " + dup + " is in the list twice. Keep it once.").setProperty("field", "hsns");
        }
        if (hsns.isEmpty() || hsns.size() > RateChangeRules.MAX_HSNS) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAX_CHANGE_HSN_COUNT",
                    "Choose 1 to " + RateChangeRules.MAX_HSNS + " HSN codes.").setProperty("field", "hsns");
        }
        LocalDate today = RateChangeRules.today(clock);
        if (in.effectiveFrom().isBefore(today)) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAX_CHANGE_DATE_PAST",
                    "The change date can't be in the past.").setProperty("field", "effectiveFrom");
        }
        if (in.notes() != null && in.notes().trim().length() > RateChangeRules.NOTES_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED",
                    "Keep notes to " + RateChangeRules.NOTES_MAX + " characters.").setProperty("field", "notes");
        }
        TaxRate rate = rates.findByTenantIdAndId(tenantId, in.taxRateId()).orElseThrow(
                () -> new MarunthagamException(ErrorKind.INVALID, "TAX_RATE_NOT_FOUND", "Choose one of your tax rates.")
                        .setProperty("field", "taxRateId"));
        if (!rate.covers(in.effectiveFrom())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "TAX_RATE_PERIOD_MISMATCH",
                    "This rate applies from " + rate.getValidFrom()
                            + (rate.getValidTo() == null ? "" : " to " + rate.getValidTo())
                            + ". Pick a change date inside that period.").setProperty("field", "effectiveFrom");
        }
        return new Checked(tenantId, hsns, rate, in.effectiveFrom());
    }

    private RateChangeStatus status(Checked c, String hsn, Optional<HsnTax> current) {
        // A row starting on the change date itself is "later": ending it the day before would be before its start.
        boolean later = codes.startsOnOrAfter(c.tenantId(), hsn, c.from());
        return RateChangeRules.status(current.map(h -> h.getTaxRate().getRate()).orElse(null), current.map(h -> h.getTaxRate().getCess()).orElse(null),
                later, c.rate().getRate(), c.rate().getCess());
    }

    private static RateChangeLineResponse line(String hsn, RateChangeStatus status, Optional<HsnTax> current, Impact i) {
        return new RateChangeLineResponse(hsn, status, current.map(x -> TaxRules.show(x.getTaxRate().getRate())).orElse(null),
                current.map(x -> TaxRules.show(x.getTaxRate().getCess())).orElse(null), i == null ? 0 : i.getMedicines(),
                i == null ? 0 : i.getBatches(), RateChangeRules.amount(i == null ? null : i.getStockQty()),
                RateChangeRules.amount(i == null ? null : i.getStockValue()), i == null ? 0 : i.getOpenOrders());
    }

    /** By HSN. The codes are digits only (checked before), so a comma list is safe. */
    private Map<String, Impact> impact(UUID tenantId, List<String> hsns) {
        return changes.impact(tenantId, String.join(",", hsns)).stream().collect(Collectors.toMap(Impact::getHsn, i -> i));
    }

    private static RateChangeLine.Impact facts(Impact i) {
        return new RateChangeLine.Impact(i.getMedicines(), i.getBatches(), i.getStockQty(), i.getStockValue(),
                i.getOpenOrders());
    }

    /** Who made the changes; someone no longer known is left out. It may be asked for null. */
    private Map<UUID, String> people(UUID tenantId, List<RateChange> found) {
        List<UUID> ids = found.stream().map(RateChange::getCreatedBy).filter(Objects::nonNull).distinct().toList();
        Map<UUID, String> out = new HashMap<>();
        if (!ids.isEmpty()) {
            changes.people(tenantId, ids).forEach(p -> out.put(p.getId(), p.getName()));
        }
        return out;
    }

    private static String notes(String notes) {
        return notes == null || notes.isBlank() ? null : notes.trim();
    }
}
