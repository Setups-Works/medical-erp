package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnQueries;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnQueries.Outward;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** GST-13: the figures of a financial year (April to March) for GSTR-9, from posted documents. */
@Service
public class Gstr9Service {

    @Schema(name = "Gstr9")
    public record Annual(String year, List<GstPeriods.Company> companies, UUID companyId, String gstin,
            List<GstReturnService.Row3b> rows, List<HsnRow> hsn) {
    }

    @Schema(name = "Gstr9Hsn")
    public record HsnRow(String hsn, String rate, String qty, String taxable, String tax) {
    }

    private final GstReturnQueries queries;
    private final GstPeriods periods;
    private final ItcService itc;
    private final RcmService rcm;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;

    Gstr9Service(GstReturnQueries queries, GstPeriods periods, ItcService itc, RcmService rcm,
            PermissionChecker permissions, AuditRecorder audit) {
        this.queries = queries;
        this.periods = periods;
        this.itc = itc;
        this.rcm = rcm;
        this.permissions = permissions;
        this.audit = audit;
    }

    private record HsnKey(String hsn, BigDecimal rate) {
    }

    @Transactional(readOnly = true)
    public Annual annual(String year, UUID companyId) {
        permissions.require(GstReturnService.VIEW);
        if (year == null || !year.matches("20[0-9]{2}-[0-9]{2}")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAXATION_YEAR_INVALID", "Choose a financial year.")
                    .setProperty("field", "year");
        }
        UUID tenantId = TenantContext.requireTenantId();
        var company = periods.company(companyId);
        LocalDate from = LocalDate.of(Integer.parseInt(year.substring(0, 4)), 4, 1);
        LocalDate to = from.plusYears(1).minusDays(1);
        TaxSum b2b = new TaxSum();
        TaxSum b2c = new TaxSum();
        TaxSum notes = new TaxSum();
        TaxSum nil = new TaxSum();
        Map<HsnKey, TaxSum> hsn = new LinkedHashMap<>();
        Map<HsnKey, BigDecimal> qty = new LinkedHashMap<>();
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (Outward l : queries.outward(tenantId, company.id(), from, to)) {
            boolean taxed = l.rate() != null && l.rate().signum() != 0;
            boolean registered = l.gstin() != null && !l.gstin().isBlank();
            TaxSum into = !taxed ? nil : l.note() ? notes : registered ? b2b : b2c;
            into.add(!taxed && l.note() ? -1 : 1, l.taxable(), l.igst(), l.cgst(), l.sgst(),
                    seen.add(l.docId()) ? l.cess() : null);
            if (l.hsn() != null) {
                int sign = l.note() ? -1 : 1;
                HsnKey key = new HsnKey(l.hsn(), TaxSum.zero(l.rate()));
                hsn.computeIfAbsent(key, k -> new TaxSum()).add(sign, l.taxable(), l.igst(), l.cgst(), l.sgst(), null);
                qty.merge(key, TaxSum.zero(l.qty()).multiply(BigDecimal.valueOf(sign)), BigDecimal::add);
            }
        }
        TaxSum available = new TaxSum();
        TaxSum blocked = new TaxSum();
        for (int i = 0; i < 12; i++) {
            var credit = itc.totals(tenantId, company.id(), YearMonth.from(from).plusMonths(i));
            add(available, 1, credit.available());
            add(blocked, 1, credit.blocked());
        }
        TaxSum reverse = rcm.totals(tenantId, company.id(), from, to);
        TaxSum net = add(add(add(new TaxSum(), 1, b2b), 1, b2c), -1, notes);
        List<GstReturnService.Row3b> rows = new ArrayList<>();
        rows.add(row("4A", "Supplies to consumers", b2c));
        rows.add(row("4B", "Supplies to registered businesses", b2b));
        rows.add(row("4G", "Inward supplies under reverse charge", reverse));
        rows.add(row("4I", "Credit notes", notes));
        rows.add(row("4N", "Net taxable supplies", net));
        rows.add(row("5D/E", "Nil rated and exempt supplies", nil));
        rows.add(row("6B", "Credit on purchases", available));
        rows.add(row("6C/D", "Credit on reverse charge", reverse));
        rows.add(row("7H", "Credit reversed or not taken", blocked));
        rows.add(row("7J", "Net credit available", add(add(add(new TaxSum(), 1, available), 1, reverse), -1, blocked)));
        rows.add(row("9", "Tax payable", add(add(new TaxSum(), 1, net), 1, reverse)));
        List<HsnRow> table = hsn.entrySet().stream().map(e -> new HsnRow(e.getKey().hsn(),
                e.getKey().rate().stripTrailingZeros().toPlainString(),
                qty.get(e.getKey()).stripTrailingZeros().toPlainString(), TaxSum.money(e.getValue().taxable),
                TaxSum.money(e.getValue().tax()))).toList();
        return new Annual(year, periods.options(), company.id(), company.gstin(), rows, table);
    }

    @Transactional
    public GstReturnService.File export(String year, UUID companyId) {
        Annual a = annual(year, companyId);
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.GST_RETURN, a.companyId(),
                "Exported GSTR-9 figures for " + year));
        StringBuilder csv = new StringBuilder("Table,Description,Taxable,IGST,CGST,SGST,Cess\r\n");
        a.rows().forEach(r -> csv.append(String.join(",", r.code(), '"' + r.label() + '"', r.taxable(), r.igst(),
                r.cgst(), r.sgst(), r.cess())).append("\r\n"));
        csv.append("\r\nHSN,Rate,Quantity,Taxable,Tax\r\n");
        a.hsn().forEach(h -> csv.append(String.join(",", h.hsn().replaceAll("[^0-9A-Za-z]", ""), h.rate(), h.qty(),
                h.taxable(), h.tax())).append("\r\n"));
        return new GstReturnService.File("gstr9-" + year + ".csv", "text/csv",
                csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static TaxSum add(TaxSum into, int sign, TaxSum s) {
        return into.add(sign, s.taxable, s.igst, s.cgst, s.sgst, s.cess);
    }

    private static GstReturnService.Row3b row(String code, String label, TaxSum s) {
        return new GstReturnService.Row3b(code, label, TaxSum.money(s.taxable), TaxSum.money(s.igst),
                TaxSum.money(s.cgst), TaxSum.money(s.sgst), TaxSum.money(s.cess));
    }
}
