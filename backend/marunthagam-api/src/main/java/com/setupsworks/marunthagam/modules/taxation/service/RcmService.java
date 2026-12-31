package com.setupsworks.marunthagam.modules.taxation.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.api.RcmPosted;
import com.setupsworks.marunthagam.modules.taxation.domain.RcmSupply;
import com.setupsworks.marunthagam.modules.taxation.dto.request.CancelRcmRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.request.PostRcmRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RcmBranchResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RcmRegisterResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.RcmSupplyResponse;
import com.setupsworks.marunthagam.modules.taxation.mapper.RcmSupplyMapper;
import com.setupsworks.marunthagam.modules.taxation.repository.RcmSupplyRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.InputTaxCredit;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** GST-12: inward supplies taxed under reverse charge, with a self-invoice and the liability posted to the books. */
@Service
public class RcmService {

    private final RcmSupplyRepository supplies;
    private final RcmSupplyMapper mapper;
    private final Clock clock;
    private final GstPeriods periods;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;

    private final InputTaxCredit inputCredit;
    RcmService(RcmSupplyRepository supplies, RcmSupplyMapper mapper, Clock clock, GstPeriods periods, AuditRecorder audit,
            ApplicationEventPublisher events,
            InputTaxCredit inputCredit) {
        this.inputCredit = inputCredit;
        this.supplies = supplies;
        this.mapper = mapper;
        this.clock = clock;
        this.periods = periods;
        this.audit = audit;
        this.events = events;
    }

    /** Posted supplies of the dates, for GSTR-3B and GSTR-9. */
    List<RcmSupply> lines(UUID tenantId, UUID companyId, LocalDate from, LocalDate to) {
        return supplies.findPosted(tenantId, companyId, from, to);
    }

    TaxSum totals(UUID tenantId, UUID companyId, LocalDate from, LocalDate to) {
        TaxSum sum = new TaxSum();
        lines(tenantId, companyId, from, to)
                .forEach(s -> sum.add(1, s.getTaxable(), s.getIgst(), s.getCgst(), s.getSgst(), null));
        return sum;
    }

    @Transactional(readOnly = true)
    public RcmRegisterResponse register(String period, UUID companyId) {
        return read(TenantContext.requireTenantId(), period, periods.company(companyId).id());
    }

    private RcmRegisterResponse read(UUID tenantId, String period, UUID companyId) {
        YearMonth month = GstPeriods.month(period);
        List<RcmSupplyResponse> items = supplies.findOfPeriod(tenantId, companyId, month.atDay(1), month.atEndOfMonth()).stream()
                .map(mapper::toResponse).toList();
        TaxSum sum = totals(tenantId, companyId, month.atDay(1), month.atEndOfMonth());
        List<RcmBranchResponse> branches = supplies.branchesOf(tenantId, companyId).stream().map(mapper::toBranch).toList();
        return new RcmRegisterResponse(period, periods.options(), companyId, branches, items, TaxSum.money(sum.taxable),
                TaxSum.money(sum.tax()));
    }

    /** The client's id makes a repeated post return the first document. */
    @Transactional
    public RcmRegisterResponse post(PostRcmRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID companyId = supplies.companyOf(tenantId, in.branchId())
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "TAXATION_BRANCH_NOT_FOUND",
                        "We couldn’t find that branch.").setProperty("field", "branchId"));
        String period = YearMonth.from(in.docDate()).toString();
        if (supplies.findForUpdate(tenantId, in.id()).isPresent()) {
            return read(tenantId, period, companyId);
        }
        int start = in.docDate().getMonthValue() >= 4 ? in.docDate().getYear() : in.docDate().getYear() - 1;
        String fy = start + "-" + String.format("%02d", (start + 1) % 100);
        supplies.lockNumbers(tenantId + ":rcm:" + companyId + fy);
        RcmSupply supply = supplies.saveAndFlush(new RcmSupply(new RcmSupply.Key(tenantId, in.id()), in.branchId(), companyId,
                new RcmSupply.Number(fy, supplies.lastNumber(tenantId, companyId, fy) + 1),
                new RcmSupply.Purchase(in.docDate(), in.supplierName().strip(),
                        in.supplierGstin() == null || in.supplierGstin().isBlank() ? null : in.supplierGstin(),
                        in.description().strip(), in.hsnSac(), in.interState(), in.taxable(), in.gstRate()),
                inputCredit.claims(tenantId, in.branchId()), TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GST_RETURN, in.id(), "Posted self-invoice " + supply.getDocNo()));
        events.publishEvent(event(supply, false));
        return read(tenantId, period, companyId);
    }

    /** A posted self-invoice is never edited: it is cancelled and its voucher reversed. */
    @Transactional
    public RcmRegisterResponse cancel(UUID id, CancelRcmRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        RcmSupply supply = supplies.findForUpdate(tenantId, id).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "TAXATION_RCM_NOT_FOUND", "We couldn’t find that self-invoice."));
        if (supply.isPosted()) {
            supply.cancel(in.reason().strip(), clock.instant());
            supplies.flush();
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GST_RETURN, id,
                    "Cancelled self-invoice " + supply.getDocNo()));
            events.publishEvent(event(supply, true));
        }
        return read(tenantId, YearMonth.from(supply.getDocDate()).toString(), supply.getCompanyId());
    }

    private static RcmPosted event(RcmSupply s, boolean cancelled) {
        return new RcmPosted(s.getTenantId(), s.getBranchId(), s.getDocId(), s.getDocNo(), s.getDocDate(), s.getCgst(),
                s.getSgst(), s.getIgst(), cancelled, s.isInputCredit());
    }
}
