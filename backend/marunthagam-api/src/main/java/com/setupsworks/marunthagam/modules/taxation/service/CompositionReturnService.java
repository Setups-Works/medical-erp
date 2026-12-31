package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.taxation.domain.CompositionRule;
import com.setupsworks.marunthagam.modules.taxation.domain.Inward;
import com.setupsworks.marunthagam.modules.taxation.domain.Outward;
import com.setupsworks.marunthagam.modules.taxation.domain.RcmSupply;
import com.setupsworks.marunthagam.modules.taxation.dto.response.CompositionQuarterResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.CompositionReturnsResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.GstFileContent;
import com.setupsworks.marunthagam.modules.taxation.dto.response.Gstr3bRowResponse;
import com.setupsworks.marunthagam.modules.taxation.repository.CompositionRuleRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GST-07: the figures of a composition company's quarterly CMP-08 and annual GSTR-4, from posted documents. Prepared to
 * check and type into the portal; nothing is filed from here. Interest and late fee are not computed.
 */
@Service
public class CompositionReturnService {

    private record Turnover(TaxSum goods, TaxSum services, TaxSum exempt, TaxSum exemptServices) {
    }

    private final GstReturnReader queries;
    private final GstPeriods periods;
    private final RcmService rcm;
    private final TaxRateDirectory rates;
    private final CompositionRuleRepository rules;
    private final AuditRecorder audit;

    CompositionReturnService(GstReturnReader queries, GstPeriods periods, RcmService rcm, TaxRateDirectory rates,
            CompositionRuleRepository rules, AuditRecorder audit) {
        this.queries = queries;
        this.periods = periods;
        this.rcm = rcm;
        this.rates = rates;
        this.rules = rules;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public CompositionReturnsResponse year(String year, UUID companyId) {
        if (year == null || !year.matches("20[0-9]{2}-[0-9]{2}")) {
            throw badYear();
        }
        UUID tenantId = TenantContext.requireTenantId();
        var company = periods.company(companyId);
        LocalDate start = LocalDate.of(Integer.parseInt(year.substring(0, 4)), 4, 1);
        LocalDate end = start.plusYears(1).minusDays(1);
        // The annual form is the one in force at the year's end.
        CompositionRule yearRule = rule(end);
        Map<String, Boolean> exemptCache = new HashMap<>();
        List<CompositionQuarterResponse> quarters = new ArrayList<>();
        TaxSum goods = new TaxSum();
        TaxSum services = new TaxSum();
        TaxSum taxed = new TaxSum();
        TaxSum exempt = new TaxSum();
        TaxSum reverse = new TaxSum();
        TaxSum payable = new TaxSum();
        // Negative tax is carried to the next quarter, head by head (CMP-08 instruction 4).
        TaxSum carried = new TaxSum();
        for (int q = 0; q < 4; q++) {
            LocalDate from = start.plusMonths(3L * q);
            LocalDate to = from.plusMonths(3).minusDays(1);
            CompositionRule rule = rule(from);
            Turnover t = turnover(queries.outward(tenantId, company.id(), from, to), exemptCache);
            TaxSum g = outward(t.goods(), t.exempt(), rule);
            TaxSum s = outward(t.services(), t.exemptServices(), rule);
            TaxSum inward = rcm.totals(tenantId, company.id(), from, to);
            TaxSum due = add(add(add(new TaxSum(), 1, g), 1, s), 1, inward);
            TaxSum net = add(add(new TaxSum(), 1, taxOnly(due)), 1, carried);
            TaxSum pay = new TaxSum().add(1, null, net.igst.max(BigDecimal.ZERO), net.cgst.max(BigDecimal.ZERO),
                    net.sgst.max(BigDecimal.ZERO), null);
            carried = new TaxSum().add(1, null, net.igst.min(BigDecimal.ZERO), net.cgst.min(BigDecimal.ZERO),
                    net.sgst.min(BigDecimal.ZERO), null);
            List<Gstr3bRowResponse> rows = new ArrayList<>(supplyRows("", rule.isSplit(), g, s, inward));
            rows.add(row("3", rule.isSplit() ? "Tax payable (1 + 1(a) + 2)" : "Tax payable (1 + 2)", taxOnly(due)));
            quarters.add(new CompositionQuarterResponse(q + 1, from, to, to.plusMonths(1).withDayOfMonth(rule.getCmp08DueDay()), rows,
                    TaxSum.money(pay.tax())));
            add(goods, 1, g);
            add(services, 1, s);
            add(taxed, 1, percentOf(add(add(new TaxSum(), 1, t.goods()), 1, t.services()), rule));
            add(exempt, 1, add(add(new TaxSum(), 1, t.exempt()), 1, t.exemptServices()));
            add(reverse, 1, inward);
            add(payable, 1, taxOnly(due));
        }

        // Table 4: rate-wise and supplier-wise. 4A registered, 4B registered reverse charge, 4C unregistered.
        Map<String, TaxSum> bySupplier = new TreeMap<>();
        TaxSum a4 = new TaxSum();
        TaxSum b4 = new TaxSum();
        TaxSum c4 = new TaxSum();
        for (Inward l : queries.inward(tenantId, company.id(), start, end)) {
            boolean registered = l.gstin() != null && !l.gstin().isBlank();
            int sign = l.note() ? -1 : 1;
            (registered ? a4 : c4).add(sign, l.taxable(), l.igst(), l.cgst(), l.sgst(), null);
            bySupplier.computeIfAbsent(key(registered ? "4A" : "4C", l.gstin(), l.supplier(), l.rate()), k -> new TaxSum())
                    .add(sign, l.taxable(), l.igst(), l.cgst(), l.sgst(), null);
        }
        Map<BigDecimal, TaxSum> reverseByRate = new TreeMap<>();
        for (RcmSupply s : rcm.lines(tenantId, company.id(), start, end)) {
            boolean registered = s.getSupplierGstin() != null && !s.getSupplierGstin().isBlank();
            (registered ? b4 : c4).add(1, s.getTaxable(), s.getIgst(), s.getCgst(), s.getSgst(), null);
            bySupplier.computeIfAbsent(key(registered ? "4B" : "4C", s.getSupplierGstin(), s.getSupplierName(), s.getGstRate()), k -> new TaxSum())
                    .add(1, s.getTaxable(), s.getIgst(), s.getCgst(), s.getSgst(), null);
            reverseByRate.computeIfAbsent(s.getGstRate().stripTrailingZeros(), k -> new TaxSum())
                    .add(1, s.getTaxable(), s.getIgst(), s.getCgst(), s.getSgst(), null);
        }
        List<Gstr3bRowResponse> annual = new ArrayList<>(List.of(
                row("4A", "Inward supplies from a registered supplier (not reverse charge)", a4),
                row("4B", "Inward supplies from a registered supplier (reverse charge)", b4),
                row("4C", "Inward supplies from an unregistered supplier", c4),
                row("4D", "Import of service (not recorded)", new TaxSum())));
        annual.addAll(supplyRows("5.", yearRule.isSplit(), goods, services, reverse));
        annual.add(row("5.3", "Tax paid through CMP-08", payable));
        BigDecimal percent = yearRule.getCgstPercent().add(yearRule.getSgstPercent()).stripTrailingZeros();
        annual.add(row("6", "Outward at " + percent.toPlainString() + "%", taxed));
        annual.add(row("6", "Outward, exempt and nil-rated", exempt));
        reverseByRate.forEach((rate, sum) -> annual.add(row("6", "Inward, reverse charge at " + rate.toPlainString() + "%", sum)));
        List<Gstr3bRowResponse> suppliers = bySupplier.entrySet().stream().map(e -> {
            String[] k = e.getKey().split("\t", 2);
            return row(k[0], k[1].replace('\t', ' '), e.getValue());
        }).toList();
        LocalDate annualDue = LocalDate.of(start.getYear() + 1, yearRule.getGstr4DueMonth(), yearRule.getGstr4DueDay());
        return new CompositionReturnsResponse(year, periods.options(), company.id(), company.gstin(),
                "COMPOSITION".equals(company.registrationType()), quarters, annual, suppliers, annualDue);
    }

    private static String key(String table, String gstin, String supplier, BigDecimal rate) {
        return table + "\t" + (gstin == null || gstin.isBlank() ? "No GSTIN" : gstin) + "\t" + supplier + " @ "
                + TaxSum.zero(rate).stripTrailingZeros().toPlainString() + "%";
    }

    /** Value is the whole turnover; tax is on the taxable part only. */
    private static TaxSum outward(TaxSum taxable, TaxSum exempt, CompositionRule rule) {
        TaxSum tax = percentOf(taxable, rule);
        return new TaxSum().add(1, taxable.taxable.add(exempt.taxable), null, tax.cgst, tax.sgst, null);
    }

    private static TaxSum percentOf(TaxSum of, CompositionRule rule) {
        return new TaxSum().add(1, of.taxable, null, percent(of.taxable, rule.getCgstPercent()), percent(of.taxable, rule.getSgstPercent()),
                null);
    }

    /** CMP-08 Table 3 rows 1 and 2, and the same rows of GSTR-4 Table 5. A pharmacy makes no supply through an ECO. */
    private static List<Gstr3bRowResponse> supplyRows(String table, boolean split, TaxSum goods, TaxSum services,
            TaxSum inward) {
        TaxSum outward = add(add(new TaxSum(), 1, goods), 1, services);
        var reverse = row(table + "2", "Inward supplies under reverse charge, including import of services", inward);
        if (!split) {
            return List.of(row(table + "1", "Outward supplies, including exempt supplies", outward), reverse);
        }
        return List.of(row(table + "1", "Outward supplies of goods, including exempt", goods),
                row(table + "1(a)", "Outward supplies of services, including exempt (not through an ECO)", services),
                row(table + "1(b)", "Services through an ECO that pays the tax (not recorded)", new TaxSum()), reverse);
    }

    /** {@code quarter} 1 to 4 gives that CMP-08; null gives the year's GSTR-4 figures. */
    @Transactional
    public GstFileContent export(String year, UUID companyId, Integer quarter) {
        CompositionReturnsResponse r = year(year, companyId);
        if (quarter != null && (quarter < 1 || quarter > 4)) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAXATION_QUARTER_INVALID", "Choose a quarter.")
                    .setProperty("field", "quarter");
        }
        String name = quarter == null ? "gstr4-" + year : "cmp08-" + year + "-q" + quarter;
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.GST_RETURN, r.companyId(), "Exported " + name));
        StringBuilder csv = new StringBuilder("Table,Description,Value,IGST,CGST,SGST,Cess\r\n");
        List<Gstr3bRowResponse> rows = new ArrayList<>(quarter == null ? r.annual() : r.quarters().get(quarter - 1).rows());
        if (quarter == null) {
            rows.addAll(r.suppliers());
        }
        rows.forEach(x -> csv.append(String.join(",", x.code(), '"' + x.label().replace("\"", "\"\"") + '"', x.taxable(),
                x.igst(), x.cgst(), x.sgst(), x.cess())).append("\r\n"));
        return new GstFileContent(name + ".csv", "text/csv", csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Outward value net of returns. A line is exempt when its HSN carries a 0% rate on that date, otherwise taxable;
     * a code starting 99 is a service.
     */
    private Turnover turnover(List<Outward> lines, Map<String, Boolean> cache) {
        Turnover t = new Turnover(new TaxSum(), new TaxSum(), new TaxSum(), new TaxSum());
        for (Outward l : lines) {
            boolean isExempt = (l.rate() == null || l.rate().signum() == 0) && l.hsn() != null
                    && cache.computeIfAbsent(l.hsn() + "|" + l.date(), k -> rates.forHsn(l.hsn(), l.date())
                            .map(x -> x.rate().signum() == 0).orElse(false));
            boolean service = l.hsn() != null && l.hsn().startsWith("99");
            (service ? isExempt ? t.exemptServices() : t.services() : isExempt ? t.exempt() : t.goods())
                    .add(l.note() ? -1 : 1, l.taxable(), null, null, null, null);
        }
        return t;
    }

    private CompositionRule rule(LocalDate on) {
        return rules.findFirstByValidFromLessThanEqualOrderByValidFromDesc(on)
                .orElseThrow(CompositionReturnService::badYear);
    }

    private static MarunthagamException badYear() {
        return new MarunthagamException(ErrorKind.INVALID, "TAXATION_YEAR_INVALID", "Choose a financial year.")
                .setProperty("field", "year");
    }

    private static BigDecimal percent(BigDecimal of, BigDecimal pct) {
        return of.multiply(pct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    private static TaxSum add(TaxSum into, int sign, TaxSum s) {
        return into.add(sign, s.taxable, s.igst, s.cgst, s.sgst, s.cess);
    }

    private static TaxSum taxOnly(TaxSum s) {
        return new TaxSum().add(1, null, s.igst, s.cgst, s.sgst, s.cess);
    }

    private static Gstr3bRowResponse row(String code, String label, TaxSum s) {
        return new Gstr3bRowResponse(code, label, TaxSum.money(s.taxable), TaxSum.money(s.igst),
                TaxSum.money(s.cgst), TaxSum.money(s.sgst), TaxSum.money(s.cess));
    }
}
