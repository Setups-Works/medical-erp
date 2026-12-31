package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.domain.Gstr2bInvoice;
import com.setupsworks.marunthagam.modules.taxation.domain.ImsAction;
import com.setupsworks.marunthagam.modules.taxation.dto.request.Gstr2bImportRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.ReconciliationResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.ReconciliationRowResponse;
import com.setupsworks.marunthagam.modules.taxation.repository.Gstr2bInvoiceRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** GST-05: purchases in the books against the supplier invoices in GSTR-2B. */
@Service
public class Gstr2bService {

    private record Side(String gstin, String supplier, String invoiceNo, BigDecimal tax) {
    }

    private final Gstr2bInvoiceRepository invoices;
    private final Clock clock;
    private final GstReturnReader queries;
    private final GstPeriods periods;
    private final AuditRecorder audit;
    private final ImsService ims;
    private final BigDecimal tolerance;

    Gstr2bService(Gstr2bInvoiceRepository invoices, Clock clock, GstReturnReader queries, GstPeriods periods,
            AuditRecorder audit, ImsService ims, @Value("${meno.gst.2b-tolerance:1.00}") BigDecimal tolerance) {
        this.ims = ims;
        this.invoices = invoices;
        this.clock = clock;
        this.queries = queries;
        this.periods = periods;
        this.audit = audit;
        this.tolerance = tolerance;
    }

    @Transactional(readOnly = true)
    public ReconciliationResponse reconcile(String period, UUID companyId) {
        return read(TenantContext.requireTenantId(), period, periods.company(companyId).id());
    }

    /** A second import of a month replaces the first. */
    @Transactional
    public ReconciliationResponse importLines(String period, UUID companyId, Gstr2bImportRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID company = periods.company(companyId).id();
        String month = GstPeriods.month(period).toString();
        invoices.removeMonth(tenantId, company, month);
        UUID by = TenantContext.userId().orElse(null);
        Gstr2bInvoice.Month imported = new Gstr2bInvoice.Month(tenantId, company, month);
        invoices.saveAllAndFlush(in.lines().stream().map(l -> new Gstr2bInvoice(imported, new Gstr2bInvoice.Facts(l.gstin(),
                l.name(), l.invoiceNo().strip(), l.invoiceDate(), l.taxable(), l.tax()), by, clock.instant())).toList());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GST_RETURN, company,
                "Imported " + in.lines().size() + " GSTR-2B invoices for " + month));
        return read(tenantId, period, company);
    }

    /** Invoice numbers are compared without spaces, punctuation or leading zeros. */
    static String key(String gstin, String invoiceNo) {
        String number = invoiceNo == null ? "" : invoiceNo.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "")
                .replaceFirst("^0+", "");
        return gstin + "|" + number;
    }

    private ReconciliationResponse read(UUID tenantId, String period, UUID companyId) {
        YearMonth month = GstPeriods.month(period);
        Map<String, Side> books = new LinkedHashMap<>();
        for (var l : queries.inward(tenantId, companyId, month.atDay(1), month.atEndOfMonth())) {
            if (l.note() || l.gstin() == null || l.gstin().isBlank()) {
                continue;
            }
            BigDecimal tax = l.cgst().add(l.sgst()).add(l.igst());
            books.merge(key(l.gstin(), l.invoiceNo()), new Side(l.gstin(), l.supplier(), l.invoiceNo(), tax),
                    (a, b) -> new Side(a.gstin(), a.supplier(), a.invoiceNo(), a.tax().add(b.tax())));
        }
        Map<String, Side> portal = new LinkedHashMap<>();
        for (Gstr2bInvoice i : invoices.findOfMonth(tenantId, companyId, month.toString())) {
            portal.merge(key(i.getSupplierGstin(), i.getInvoiceNo()),
                    new Side(i.getSupplierGstin(), i.getSupplierName(), i.getInvoiceNo(), i.getTax()),
                    (a, b) -> new Side(a.gstin(), a.supplier(), a.invoiceNo(), a.tax().add(b.tax())));
        }
        var actions = ims.actions(tenantId, companyId, month.toString());
        List<ReconciliationRowResponse> rows = new ArrayList<>();
        books.forEach((k, b) -> {
            Side p = portal.get(k);
            String status = p == null ? "ONLY_BOOKS"
                    : b.tax().subtract(p.tax()).abs().compareTo(tolerance) <= 0 ? "MATCHED" : "MISMATCH";
            ImsAction action = actions.get(k);
            if (p != null && action != null && !"ACCEPTED".equals(action.getAction())) {
                status = action.getAction();
            }
            rows.add(new ReconciliationRowResponse(status, b.gstin(), b.supplier(), b.invoiceNo(), TaxSum.money(b.tax()),
                    p == null ? null : TaxSum.money(p.tax())));
        });
        portal.forEach((k, p) -> {
            if (!books.containsKey(k)) {
                rows.add(new ReconciliationRowResponse("ONLY_PORTAL", p.gstin(), p.supplier(), p.invoiceNo(), null, TaxSum.money(p.tax())));
            }
        });
        rows.sort(java.util.Comparator.comparing((ReconciliationRowResponse r) -> r.status().equals("MATCHED")).thenComparing(ReconciliationRowResponse::gstin));
        return new ReconciliationResponse(period, periods.options(), companyId, !portal.isEmpty(), count(rows, "MATCHED"),
                count(rows, "MISMATCH"), count(rows, "ONLY_PORTAL"), count(rows, "ONLY_BOOKS"), rows);
    }

    private static long count(List<ReconciliationRowResponse> rows, String status) {
        return rows.stream().filter(r -> r.status().equals(status)).count();
    }
}
