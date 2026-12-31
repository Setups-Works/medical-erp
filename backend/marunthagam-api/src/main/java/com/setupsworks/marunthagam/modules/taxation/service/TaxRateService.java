package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRate;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;
import com.setupsworks.marunthagam.modules.taxation.dto.request.CreateTaxRateRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.TaxRatePageResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.TaxRatePresetsResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.TaxRateResponse;
import com.setupsworks.marunthagam.modules.taxation.mapper.TaxRateMapper;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRatePresetRepository;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRateRepository;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRateRepository.Uses;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tenant's GST rate master (/gst/settings, GST-09). The controller checks the permission. No rate is added for a
 * business: presets only fill the form, and the business saves what applies. Rules (this task's own, Prakalya to confirm): a saved rate is never edited, only its
 * end date can be set or changed (end it and add a new row for a change); no delete; two rows with the same rate and
 * cess never overlap; an end date can't move before the start of an HSN mapping that uses the rate.
 */
@Service
public class TaxRateService {

    private static final String START_KEY = "uq_tax_rate_start";
    /** The last day of a period without an end, for comparing. */
    static final LocalDate OPEN = LocalDate.of(9999, 12, 31);

    private final TaxRateRepository rates;
    private final TaxRatePresetRepository presets;
    private final TaxRateMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;

    TaxRateService(TaxRateRepository rates, TaxRatePresetRepository presets, TaxRateMapper mapper, AuditRecorder audit,
            Clock clock, ApprovalGate approvals) {
        this.rates = rates;
        this.presets = presets;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
        this.approvals = approvals;
    }

    @Transactional(readOnly = true)
    public TaxRatePresetsResponse presets() {
        return new TaxRatePresetsResponse(presets.findInOrder().stream().map(mapper::toPreset).toList());
    }

    /** {@code active}: null for all, true for those in force today, false for the others. */
    @Transactional(readOnly = true)
    public TaxRatePageResponse list(Boolean active, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String state = state(active);
        LocalDate today = LocalDate.now(clock);
        long total = rates.countMatching(tenantId, state, today);
        return new TaxRatePageResponse(responses(tenantId, rates.findMatching(tenantId, state, today, Paging.at(page, size))),
                page, size, total, (int) ((total + size - 1) / size));
    }

    /** How the repositories name it. */
    static String state(Boolean active) {
        return active == null ? "ALL" : active ? "RUNNING" : "OTHER";
    }

    @Transactional
    public TaxRateResponse create(CreateTaxRateRequest c) {
        UUID tenantId = TenantContext.requireTenantId();
        BigDecimal rate = TaxRules.percent("rate", c.rate());
        BigDecimal cess = TaxRules.percent("cess", c.cess() == null ? "0" : c.cess());
        TaxRules.period(c.validFrom(), c.validTo());
        if (rates.startTaken(tenantId, rate, cess, c.validFrom())) {
            throw duplicate();
        }
        if (rates.overlaps(tenantId, rate, cess, c.validFrom(), last(c.validTo()), UUID.randomUUID())) {
            throw overlap();
        }
        approvals.requireSecondPerson("SETTING_TAX", "RATE|" + TaxRules.show(rate) + "|" + TaxRules.show(cess) + "|" + c.validFrom() + "|" + c.validTo(),
                "Add tax rate " + TaxRules.show(rate) + "%, cess " + TaxRules.show(cess) + "%, from " + c.validFrom() + (c.validTo() == null ? "" : " to " + c.validTo()));
        TaxRate saved;
        try {
            saved = rates.saveAndFlush(new TaxRate(tenantId, rate, cess, c.validFrom(), c.validTo(),
                    TenantContext.userId().orElse(null), clock.instant()));
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(START_KEY)) {
                throw duplicate(); // another save took it between the check and the insert
            }
            throw e;
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("rate", TaxRules.show(rate));
        after.put("cess", TaxRules.show(cess));
        after.put("validFrom", c.validFrom().toString());
        after.put("validTo", c.validTo() == null ? null : c.validTo().toString());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.TAX_RATE, saved.getId(),
                "Added tax rate " + TaxRules.show(rate) + "% from " + c.validFrom()).after(after));
        return mapper.toResponse(saved, 0);
    }

    @Transactional
    public TaxRateResponse endDate(UUID id, LocalDate validTo, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        TaxRate current = rates.findForUpdate(tenantId, id).orElseThrow(TaxRateService::notFound);
        if (current.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (validTo.equals(current.getValidTo())) {
            return response(tenantId, current); // nothing changed: no new version, no audit entry
        }
        TaxRules.period(current.getValidFrom(), validTo);
        if (rates.overlaps(tenantId, current.getRate(), current.getCess(), current.getValidFrom(), validTo, id)) {
            throw overlap();
        }
        LocalDate latest = rates.findLatestCodeStart(tenantId, id).orElse(null);
        if (latest != null && validTo.isBefore(latest)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "TAX_RATE_PERIOD_MISMATCH",
                    "An HSN rate using this rate starts on " + latest + ". End that one first, or pick a later date.")
                    .setProperty("field", "validTo");
        }
        approvals.requireSecondPerson("SETTING_TAX", "RATE_END|" + id + "|" + version + "|" + validTo, "End tax rate " + TaxRules.show(current.getRate()) + "% on " + validTo);
        LocalDate before = current.getValidTo();
        current.endOn(validTo, TenantContext.userId().orElse(null), clock.instant());
        rates.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TAX_RATE, id,
                "Ended tax rate " + TaxRules.show(current.getRate()) + "% on " + validTo)
                .before(Map.of("validTo", String.valueOf(before))).after(Map.of("validTo", validTo.toString())));
        return response(tenantId, current);
    }

    private TaxRateResponse response(UUID tenantId, TaxRate rate) {
        return responses(tenantId, List.of(rate)).getFirst();
    }

    private List<TaxRateResponse> responses(UUID tenantId, List<TaxRate> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, Long> uses = rates.countUses(tenantId, found.stream().map(TaxRate::getId).toList()).stream()
                .collect(Collectors.toMap(Uses::getRateId, Uses::getCodes));
        return found.stream().map(r -> mapper.toResponse(r, uses.getOrDefault(r.getId(), 0L))).toList();
    }

    static LocalDate last(LocalDate validTo) {
        return validTo == null ? OPEN : validTo;
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "TAX_RATE_NOT_FOUND", "This tax rate doesn't exist.");
    }

    private static MarunthagamException duplicate() {
        return new MarunthagamException(ErrorKind.CONFLICT, "TAX_RATE_DUPLICATE",
                "This rate and cess already start on that date.");
    }

    private static MarunthagamException overlap() {
        return new MarunthagamException(ErrorKind.CONFLICT, "TAX_RATE_OVERLAP",
                "The same rate and cess already apply in part of this period. End the earlier one first.");
    }
}
