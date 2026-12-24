package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnQueries;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnQueries.Inward;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnQueries.Outward;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * GST-07: the figures of a composition company's quarterly CMP-08 and annual GSTR-4, from posted documents. Prepared to
 * check and type into the portal; nothing is filed from here. Interest and late fee are not computed.
 */
@Service
public class CompositionReturnService {

    @Schema(name = "CompositionQuarter")
    public record Quarter(int quarter, LocalDate from, LocalDate to, LocalDate due, List<GstReturnService.Row3b> rows,
            String taxPayable) {
    }

    @Schema(name = "CompositionReturns")
    public record Returns(String year, List<GstPeriods.Company> companies, UUID companyId, String gstin,
            boolean composition, List<Quarter> quarters, List<GstReturnService.Row3b> annual, LocalDate annualDue) {
    }

    private record Rule(BigDecimal cgst, BigDecimal sgst, int cmp08Day, int gstr4Month, int gstr4Day) {
    }

    private record Turnover(TaxSum taxed, TaxSum exempt) {
    }

    private final GstReturnQueries queries;
    private final GstPeriods periods;
    private final RcmService rcm;
    private final TaxRateDirectory rates;
    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;

    CompositionReturnService(GstReturnQueries queries, GstPeriods periods, RcmService rcm, TaxRateDirectory rates,
            JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit) {
        this.queries = queries;
        this.periods = periods;
        this.rcm = rcm;
        this.rates = rates;
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Returns year(String year, UUID companyId) {
        permissions.require(GstReturnService.VIEW);
        if (year == null || !year.matches("20[0-9]{2}-[0-9]{2}")) {
            throw badYear();
        }
        UUID tenantId = TenantContext.requireTenantId();
        var company = periods.company(companyId);
        LocalDate start = LocalDate.of(Integer.parseInt(year.substring(0, 4)), 4, 1);
        Rule yearRule = rule(start);
        Map<String, Boolean> exemptCache = new HashMap<>();
        List<Quarter> quarters = new ArrayList<>();
        TaxSum taxed = new TaxSum();
        TaxSum exempt = new TaxSum();
        TaxSum reverse = new TaxSum();
        TaxSum payable = new TaxSum();
        for (int q = 0; q < 4; q++) {
            LocalDate from = start.plusMonths(3L * q);
            LocalDate to = from.plusMonths(3).minusDays(1);
            Rule rule = rule(from);
            Turnover t = turnover(queries.outward(tenantId, company.id(), from, to), exemptCache);
            TaxSum outward = new TaxSum().add(1, t.taxed().taxable.add(t.exempt().taxable), null,
                    percent(t.taxed().taxable, rule.cgst()), percent(t.taxed().taxable, rule.sgst()), null);
            TaxSum inward = rcm.totals(tenantId, company.id(), from, to);
            TaxSum due = add(add(new TaxSum(), 1, outward), 1, inward);
            quarters.add(new Quarter(q + 1, from, to, to.plusMonths(1).withDayOfMonth(rule.cmp08Day()), List.of(
                    row("1", "Outward supplies, including exempt supplies", outward),
                    row("2", "Inward supplies under reverse charge", inward),
                    row("3", "Tax payable (1 + 2)", taxOnly(due))), TaxSum.money(due.tax())));
            add(taxed, 1, new TaxSum().add(1, t.taxed().taxable, null, outward.cgst, outward.sgst, null));
            add(exempt, 1, t.exempt());
            add(reverse, 1, inward);
            add(payable, 1, taxOnly(due));
        }
        TaxSum registered = new TaxSum();
        TaxSum unregistered = new TaxSum();
        for (Inward l : queries.inward(tenantId, company.id(), start, start.plusYears(1).minusDays(1))) {
            TaxSum into = l.gstin() == null || l.gstin().isBlank() ? unregistered : registered;
            into.add(l.note() ? -1 : 1, l.taxable(), l.igst(), l.cgst(), l.sgst(), null);
        }
        List<GstReturnService.Row3b> annual = List.of(
                row("4A", "Purchases from registered suppliers", registered),
                row("4B-4D", "Purchases under reverse charge", reverse),
                row("4C", "Purchases from unregistered suppliers", unregistered),
                row("5", "Tax declared in the year's CMP-08 statements", payable),
                row("6", "Turnover taxed under the composition scheme", taxed),
                row("6 (exempt)", "Exempt and nil-rated turnover", exempt));
        LocalDate annualDue = LocalDate.of(start.getYear() + 1, yearRule.gstr4Month(), yearRule.gstr4Day());
        return new Returns(year, periods.options(), company.id(), company.gstin(),
                "COMPOSITION".equals(company.registrationType()), quarters, annual, annualDue);
    }

    /** {@code quarter} 1 to 4 gives that CMP-08; null gives the year's GSTR-4 figures. */
    @Transactional
    public GstReturnService.File export(String year, UUID companyId, Integer quarter) {
        Returns r = year(year, companyId);
        if (quarter != null && (quarter < 1 || quarter > 4)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAXATION_QUARTER_INVALID", "Choose a quarter.")
                    .setProperty("field", "quarter");
        }
        String name = quarter == null ? "gstr4-" + year : "cmp08-" + year + "-q" + quarter;
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.GST_RETURN, r.companyId(), "Exported " + name));
        StringBuilder csv = new StringBuilder("Table,Description,Value,IGST,CGST,SGST,Cess\r\n");
        (quarter == null ? r.annual() : r.quarters().get(quarter - 1).rows()).forEach(x -> csv.append(String.join(",",
                x.code(), '"' + x.label() + '"', x.taxable(), x.igst(), x.cgst(), x.sgst(), x.cess())).append("\r\n"));
        return new GstReturnService.File(name + ".csv", "text/csv", csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Outward value net of returns. A line is exempt when its HSN carries a 0% rate on that date; otherwise taxable. */
    private Turnover turnover(List<Outward> lines, Map<String, Boolean> cache) {
        Turnover t = new Turnover(new TaxSum(), new TaxSum());
        for (Outward l : lines) {
            boolean isExempt = (l.rate() == null || l.rate().signum() == 0) && l.hsn() != null
                    && cache.computeIfAbsent(l.hsn() + "|" + l.date(), k -> rates.forHsn(l.hsn(), l.date())
                            .map(x -> x.rate().signum() == 0).orElse(false));
            (isExempt ? t.exempt() : t.taxed()).add(l.note() ? -1 : 1, l.taxable(), null, null, null, null);
        }
        return t;
    }

    private Rule rule(LocalDate on) {
        return jdbc.query("""
                select cgst_percent, sgst_percent, cmp08_due_day, gstr4_due_month, gstr4_due_day
                  from composition_return_rule where valid_from <= ? order by valid_from desc limit 1""",
                (rs, i) -> new Rule(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)),
                on).stream().findFirst().orElseThrow(CompositionReturnService::badYear);
    }

    private static MarunthagamException badYear() {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "TAXATION_YEAR_INVALID", "Choose a financial year.")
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

    private static GstReturnService.Row3b row(String code, String label, TaxSum s) {
        return new GstReturnService.Row3b(code, label, TaxSum.money(s.taxable), TaxSum.money(s.igst),
                TaxSum.money(s.cgst), TaxSum.money(s.sgst), TaxSum.money(s.cess));
    }
}
