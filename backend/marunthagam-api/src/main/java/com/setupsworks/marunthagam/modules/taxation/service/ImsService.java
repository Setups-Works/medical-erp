package com.setupsworks.marunthagam.modules.taxation.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.domain.ImsAction;
import com.setupsworks.marunthagam.modules.taxation.dto.request.ImsActionRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.ImsRegisterResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.ImsRowResponse;
import com.setupsworks.marunthagam.modules.taxation.repository.Gstr2bInvoiceRepository;
import com.setupsworks.marunthagam.modules.taxation.repository.ImsActionRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** GST-14: accept, reject or keep pending the supplier invoices imported from GSTR-2B. Nothing is sent to GSTN. */
@Service
public class ImsService {

    private final ImsActionRepository answers;
    private final Gstr2bInvoiceRepository invoices;
    private final GstPeriods periods;
    private final AuditRecorder audit;

    ImsService(ImsActionRepository answers, Gstr2bInvoiceRepository invoices, GstPeriods periods, AuditRecorder audit) {
        this.answers = answers;
        this.invoices = invoices;
        this.periods = periods;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public ImsRegisterResponse register(String period, UUID companyId) {
        return read(TenantContext.requireTenantId(), GstPeriods.month(period).toString(),
                periods.company(companyId).id());
    }

    /** The action recorded for each supplier invoice of a month, keyed like the reconciliation. */
    Map<String, ImsAction> actions(UUID tenantId, UUID companyId, String period) {
        return answers.findByTenantIdAndCompanyIdAndPeriod(tenantId, companyId, period).stream()
                .collect(Collectors.toMap(a -> a.getSupplierGstin() + "|" + a.getInvoiceKey(), a -> a));
    }

    private ImsRegisterResponse read(UUID tenantId, String period, UUID companyId) {
        var actions = actions(tenantId, companyId, period);
        List<ImsRowResponse> rows = invoices.findOfMonth(tenantId, companyId, period).stream().map(i -> {
            ImsAction a = actions.get(Gstr2bService.key(i.getSupplierGstin(), i.getInvoiceNo()));
            return new ImsRowResponse(i.getSupplierGstin(), i.getSupplierName(), i.getInvoiceNo(), i.getInvoiceDate(),
                    TaxSum.money(i.getTaxable()), TaxSum.money(i.getTax()), a == null ? "NONE" : a.getAction(),
                    a == null ? null : a.getRemarks());
        }).toList();
        return new ImsRegisterResponse(period, periods.options(), companyId, rows);
    }

    @Transactional
    public ImsRegisterResponse act(String period, UUID companyId, ImsActionRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID company = periods.company(companyId).id();
        String month = GstPeriods.month(period).toString();
        String key = Gstr2bService.key(in.gstin(), in.invoiceNo());
        String number = key.substring(key.indexOf('|') + 1);
        String remarks = in.remarks() == null || in.remarks().isBlank() ? null : in.remarks().strip();
        if ("REJECTED".equals(in.action()) && remarks == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAXATION_IMS_REMARKS", "Say why you are rejecting it.")
                    .setProperty("field", "remarks");
        }
        boolean known = invoices.findOfMonth(tenantId, company, month).stream()
                .anyMatch(i -> i.getSupplierGstin().equals(in.gstin())
                        && Gstr2bService.key(in.gstin(), i.getInvoiceNo()).equals(key));
        if (!known) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "TAXATION_IMS_NOT_FOUND", "That invoice isn’t in this month’s import.");
        }
        if ("NONE".equals(in.action())) {
            answers.remove(tenantId, company, month, in.gstin(), number);
        } else {
            answers.put(tenantId, company, month, in.gstin(), number, in.action(), remarks == null ? "" : remarks,
                    TenantContext.userId().orElseThrow());
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GST_RETURN, company,
                "IMS " + in.action() + " on " + in.invoiceNo()));
        return read(tenantId, month, company);
    }
}
