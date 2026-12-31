package com.setupsworks.marunthagam.modules.taxation.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.domain.HsnTax;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRate;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;
import com.setupsworks.marunthagam.modules.taxation.dto.request.CreateHsnRateRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnRatePageResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnRateResponse;
import com.setupsworks.marunthagam.modules.taxation.mapper.TaxRateMapper;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnTaxRepository;
import com.setupsworks.marunthagam.modules.taxation.repository.TaxRateRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * HSN to GST rate mapping (/gst/settings, GST-09). The controller checks the permission. Rules (this task's own,
 * Prakalya to confirm): an HSN is 4, 6 or 8 digits (free digits, there is no HSN master yet); a mapping points at one
 * of the tenant's rates and starts inside that rate's period; one HSN has at most one mapping on any day; a saved
 * mapping is never edited, only its end date can change (end it and add a new one for a rate change); no delete.
 */
@Service
public class HsnRateService {

    private static final String START_KEY = "uq_hsn_tax_start";
    /** Stands for "any rate" where a query needs a value. */
    private static final UUID NONE = new UUID(0, 0);

    private final HsnTaxRepository codes;
    private final TaxRateRepository rates;
    private final TaxRateMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;

    HsnRateService(HsnTaxRepository codes, TaxRateRepository rates, TaxRateMapper mapper, AuditRecorder audit, Clock clock,
            ApprovalGate approvals) {
        this.codes = codes;
        this.rates = rates;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
        this.approvals = approvals;
    }

    @Transactional(readOnly = true)
    public HsnRatePageResponse list(String q, UUID taxRateId, Boolean active, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String digits = q == null ? "" : q.trim();
        boolean anyRate = taxRateId == null;
        UUID rateId = anyRate ? NONE : taxRateId;
        String state = TaxRateService.state(active);
        LocalDate today = LocalDate.now(clock);
        long total = codes.countMatching(tenantId, "%" + digits + "%", anyRate, rateId, state, today);
        List<HsnTax> found = codes.findMatching(tenantId, "%" + digits + "%", anyRate, rateId, state, today, digits + "%",
                Paging.at(page, size));
        return new HsnRatePageResponse(found.stream().map(mapper::toResponse).toList(), page, size, total,
                (int) ((total + size - 1) / size));
    }

    @Transactional
    public HsnRateResponse create(CreateHsnRateRequest c) {
        UUID tenantId = TenantContext.requireTenantId();
        String hsn = TaxRules.hsn(c.hsn());
        TaxRules.period(c.validFrom(), c.validTo());
        TaxRate rate = rates.findByTenantIdAndId(tenantId, c.taxRateId()).orElseThrow(
                () -> new MarunthagamException(ErrorKind.INVALID, "TAX_RATE_NOT_FOUND", "Choose one of your tax rates.")
                        .setProperty("field", "taxRateId"));
        if (!rate.covers(c.validFrom())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "TAX_RATE_PERIOD_MISMATCH",
                    "This rate applies from " + rate.getValidFrom()
                            + (rate.getValidTo() == null ? "" : " to " + rate.getValidTo())
                            + ". Start the HSN rate inside that period.").setProperty("field", "validFrom");
        }
        if (codes.overlaps(tenantId, hsn, c.validFrom(), TaxRateService.last(c.validTo()), UUID.randomUUID())) {
            throw overlap();
        }
        approvals.requireSecondPerson("SETTING_TAX", "HSN|" + hsn + "|" + c.taxRateId() + "|" + c.validFrom() + "|" + c.validTo(),
                "Set HSN " + hsn + " to " + TaxRules.show(rate.getRate()) + "%, cess " + TaxRules.show(rate.getCess()) + "%, from " + c.validFrom() + (c.validTo() == null ? "" : " to " + c.validTo()));
        HsnTax saved;
        try {
            saved = codes.saveAndFlush(new HsnTax(rate, hsn, c.validFrom(), c.validTo(),
                    TenantContext.userId().orElse(null), clock.instant()));
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(START_KEY)) {
                throw overlap(); // another save took it between the check and the insert
            }
            throw e;
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("hsn", hsn);
        after.put("rate", TaxRules.show(rate.getRate()));
        after.put("cess", TaxRules.show(rate.getCess()));
        after.put("validFrom", c.validFrom().toString());
        after.put("validTo", c.validTo() == null ? null : c.validTo().toString());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.HSN_TAX, saved.getId(),
                "Set HSN " + hsn + " to " + TaxRules.show(rate.getRate()) + "% from " + c.validFrom()).after(after));
        return mapper.toResponse(saved);
    }

    @Transactional
    public HsnRateResponse endDate(UUID id, LocalDate validTo, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        HsnTax current = codes.findForUpdate(tenantId, id).orElseThrow(HsnRateService::notFound);
        if (current.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (validTo.equals(current.getValidTo())) {
            return mapper.toResponse(current); // nothing changed: no new version, no audit entry
        }
        TaxRules.period(current.getValidFrom(), validTo);
        if (codes.overlaps(tenantId, current.getHsn(), current.getValidFrom(), validTo, id)) {
            throw overlap();
        }
        approvals.requireSecondPerson("SETTING_TAX", "HSN_END|" + id + "|" + version + "|" + validTo, "End HSN " + current.getHsn() + " rate on " + validTo);
        LocalDate before = current.getValidTo();
        current.endOn(validTo, TenantContext.userId().orElse(null), clock.instant());
        codes.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.HSN_TAX, id,
                "Ended HSN " + current.getHsn() + " rate on " + validTo)
                .before(Map.of("validTo", String.valueOf(before))).after(Map.of("validTo", validTo.toString())));
        return mapper.toResponse(current);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "TAX_HSN_RATE_NOT_FOUND", "This HSN rate doesn't exist.");
    }

    private static MarunthagamException overlap() {
        return new MarunthagamException(ErrorKind.CONFLICT, "TAX_HSN_OVERLAP",
                "This HSN already has a rate in part of this period. End the earlier one first.");
    }
}
