package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnQueries;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnQueries.Outward;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory.CompanyRegistration;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.json.JsonMapper;

/**
 * Prepares, checks and exports GSTR-1 (GST-03), GSTR-3B (GST-04) and the GST summary (ACX-09, RPT-08) from posted
 * documents. It never files: the user uploads on the GST portal and records that here.
 */
@Service
public class GstReturnService {

    public static final String VIEW = "taxation.report.view";
    public static final String MANAGE = "taxation.return.manage";
    private static final Pattern GSTIN = Pattern.compile("[0-9]{2}[A-Z0-9]{13}");
    private static final DateTimeFormatter PORTAL_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final int TREND_MONTHS = 6;

    @Schema(name = "GstSection")
    public record Section(String code, String label, long documents, String taxable, String igst, String cgst,
            String sgst, String cess) {
    }

    @Schema(name = "Gstr1")
    public record Gstr1(String period, List<GstPeriods.Company> companies, UUID companyId, String gstin,
            List<Section> sections, List<String> issues) {
    }

    @Schema(name = "Gstr3bRow")
    public record Row3b(String code, String label, String taxable, String igst, String cgst, String sgst,
            String cess) {
    }

    @Schema(name = "Gstr3b")
    public record Gstr3b(String period, List<GstPeriods.Company> companies, UUID companyId, String gstin,
            List<Row3b> rows, String outputTax, String inputCredit, String cashPayable) {
    }

    @Schema(name = "GstMonth")
    public record Month(String period, String outputTax, String inputCredit, String cashPayable, LocalDate gstr1Filed,
            LocalDate gstr3bFiled) {
    }

    @Schema(name = "GstSummary")
    public record Summary(List<GstPeriods.Company> companies, UUID companyId, String gstin, List<Month> months) {
    }

    @Schema(name = "GstFilingRequest")
    public record Filing(UUID companyId,
            @NotNull @jakarta.validation.constraints.Pattern(regexp = "[0-9]{4}-(0[1-9]|1[0-2])") String period,
            @NotNull @jakarta.validation.constraints.Pattern(regexp = "GSTR1|GSTR3B") String returnType,
            @NotNull @PastOrPresent LocalDate filedOn, @Size(max = 20) String arn) {
    }

    public record File(String filename, String contentType, byte[] bytes) {
    }

    private final GstReturnQueries queries;
    private final GstPeriods periods;
    private final ItcService itc;
    private final RcmService rcm;
    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final BigDecimal b2clAbove;

    GstReturnService(GstReturnQueries queries, GstPeriods periods, ItcService itc, RcmService rcm, JdbcTemplate jdbc,
            PermissionChecker permissions, AuditRecorder audit, JsonMapper json,
            @Value("${meno.gst.b2cl-threshold:100000}") BigDecimal b2clAbove) {
        this.queries = queries;
        this.periods = periods;
        this.itc = itc;
        this.rcm = rcm;
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.b2clAbove = b2clAbove;
    }

    // ---------------------------------------------------------------- GSTR-1

    /** The outward lines of a month, sorted into the tables of GSTR-1. */
    private record Buckets(List<Outward> b2b, List<Outward> b2cl, List<Outward> b2cs, List<Outward> cdnr,
            List<Outward> cdnur, List<Outward> nil, List<Outward> all) {
    }

    private Buckets buckets(UUID tenantId, UUID companyId, YearMonth month) {
        Buckets b = new Buckets(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
                new ArrayList<>(), new ArrayList<>(),
                queries.outward(tenantId, companyId, month.atDay(1), month.atEndOfMonth()));
        for (Outward line : b.all()) {
            boolean registered = line.gstin() != null && !line.gstin().isBlank();
            boolean large = !registered && line.igst().signum() > 0
                    && TaxSum.zero(line.originalTotal()).compareTo(b2clAbove) > 0;
            if (line.rate() == null || line.rate().signum() == 0) {
                b.nil().add(line);
            } else if (line.note()) {
                // A small unregistered credit note reduces B2C small; it has no table of its own.
                (registered ? b.cdnr() : large ? b.cdnur() : b.b2cs()).add(line);
            } else {
                (registered ? b.b2b() : large ? b.b2cl() : b.b2cs()).add(line);
            }
        }
        return b;
    }

    private static Section section(String code, String label, List<Outward> lines) {
        TaxSum sum = sum(lines, code.equals("B2CS") || code.equals("NIL"));
        return new Section(code, label, lines.stream().map(Outward::docId).distinct().count(),
                TaxSum.money(sum.taxable), TaxSum.money(sum.igst), TaxSum.money(sum.cgst), TaxSum.money(sum.sgst),
                TaxSum.money(sum.cess));
    }

    /** Cess is held on the document, so it counts once per document. */
    private static TaxSum sum(List<Outward> lines, boolean net) {
        TaxSum sum = new TaxSum();
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (Outward l : lines) {
            sum.add(net && l.note() ? -1 : 1, l.taxable(), l.igst(), l.cgst(), l.sgst(),
                    seen.add(l.docId()) ? l.cess() : null);
        }
        return sum;
    }

    @Transactional(readOnly = true)
    public Gstr1 gstr1(String period, UUID companyId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        CompanyRegistration company = periods.company(companyId);
        Buckets b = buckets(tenantId, company.id(), GstPeriods.month(period));
        List<String> issues = new ArrayList<>();
        if (company.gstin() == null) {
            issues.add("This company has no GSTIN. Add it in the company profile.");
        }
        b.all().stream().filter(l -> l.gstin() != null && !l.gstin().isBlank() && !GSTIN.matcher(l.gstin()).matches())
                .map(l -> l.docNo() + ": the customer GSTIN is not valid.").distinct().forEach(issues::add);
        b.all().stream().filter(l -> !l.note() && (l.hsn() == null || l.hsn().isBlank()))
                .map(l -> l.docNo() + ": a line has no HSN code.").distinct().forEach(issues::add);
        return new Gstr1(period, periods.options(), company.id(), company.gstin(), List.of(
                section("B2B", "To registered businesses", b.b2b()),
                section("B2CL", "Large inter-state to consumers", b.b2cl()),
                section("B2CS", "Other sales to consumers (net)", b.b2cs()),
                section("CDNR", "Credit notes to businesses", b.cdnr()),
                section("CDNUR", "Large credit notes to consumers", b.cdnur()),
                section("NIL", "Nil rated and exempt (net)", b.nil())),
                issues.stream().limit(100).toList());
    }

    /** The offline-tool JSON, or a CSV of the same lines. */
    @Transactional
    public File exportGstr1(String period, UUID companyId, String format) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        CompanyRegistration company = periods.company(companyId);
        YearMonth month = GstPeriods.month(period);
        Buckets b = buckets(tenantId, company.id(), month);
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.GST_RETURN, company.id(),
                "Exported GSTR-1 for " + period));
        if ("csv".equals(format)) {
            StringBuilder csv = new StringBuilder("Document,Date,Type,GSTIN,Place of supply,HSN,Rate,Taxable,IGST,CGST,SGST\r\n");
            for (Outward l : b.all()) {
                csv.append(String.join(",", cell(l.docNo()), l.date().toString(), l.note() ? "Credit note" : "Invoice",
                        cell(l.gstin()), cell(l.pos()), cell(l.hsn()), TaxSum.money(l.rate()),
                        TaxSum.money(l.taxable()), TaxSum.money(l.igst()), TaxSum.money(l.cgst()),
                        TaxSum.money(l.sgst()))).append("\r\n");
            }
            return new File("gstr1-" + period + ".csv", "text/csv", csv.toString().getBytes(StandardCharsets.UTF_8));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("gstin", company.gstin());
        out.put("fp", month.format(DateTimeFormatter.ofPattern("MMyyyy")));
        String state = company.stateCode();
        out.put("b2b", byParty(b.b2b(), "inv", state));
        out.put("b2cl", byState(b.b2cl(), state));
        out.put("b2cs", small(b.b2cs(), state));
        out.put("cdnr", byParty(b.cdnr(), "nt", state));
        out.put("cdnur", documents(b.cdnur(), "nt", state));
        out.put("nil", Map.of("inv", nil(b.nil(), state)));
        out.put("hsn", Map.of("data", hsn(b.all())));
        out.put("doc_issue", Map.of("doc_det", List.of(Map.of("doc_num", 1, "docs",
                numbered(queries.series(tenantId, company.id(), month.atDay(1), month.atEndOfMonth()).stream()
                        .map(s -> ordered("from", s.from(), "to", s.to(), "totnum", s.total(), "cancel", s.cancelled(),
                                "net_issue", s.total() - s.cancelled()))
                        .toList())))));
        return new File("gstr1-" + period + ".json", "application/json", json.writeValueAsBytes(out));
    }

    private static String cell(String v) {
        String s = v == null ? "" : v;
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        return '"' + s.replace("\"", "\"\"") + '"';
    }

    private static Map<String, Object> ordered(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put((String) pairs[i], pairs[i + 1]);
        }
        return m;
    }

    private static List<Map<String, Object>> numbered(List<Map<String, Object>> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> m = ordered("num", i + 1);
            m.putAll(rows.get(i));
            out.add(m);
        }
        return out;
    }

    private static BigDecimal two(BigDecimal v) {
        return TaxSum.zero(v).setScale(2, RoundingMode.HALF_UP);
    }

    private static Map<String, Object> amounts(TaxSum s) {
        return ordered("txval", two(s.taxable), "iamt", two(s.igst), "camt", two(s.cgst), "samt", two(s.sgst), "csamt",
                two(s.cess));
    }

    private static String pos(Outward l, String state) {
        return l.pos() == null ? state : l.pos();
    }

    private static List<Map<String, Object>> documents(List<Outward> lines, String kind, String state) {
        Map<UUID, List<Outward>> byDoc = new LinkedHashMap<>();
        lines.forEach(l -> byDoc.computeIfAbsent(l.docId(), k -> new ArrayList<>()).add(l));
        return byDoc.values().stream().map(doc -> {
            Outward head = doc.getFirst();
            Map<BigDecimal, TaxSum> rates = new TreeMap<>();
            doc.forEach(l -> rates.computeIfAbsent(l.rate(), k -> new TaxSum()).add(1, l.taxable(), l.igst(),
                    l.cgst(), l.sgst(), null));
            List<Map<String, Object>> items = new ArrayList<>();
            rates.forEach((rate, s) -> {
                Map<String, Object> det = ordered("rt", rate);
                det.putAll(amounts(s));
                items.add(ordered("num", items.size() + 1, "itm_det", det));
            });
            boolean note = kind.equals("nt");
            Map<String, Object> m = ordered(note ? "nt_num" : "inum", head.docNo(), note ? "nt_dt" : "idt",
                    PORTAL_DATE.format(head.date()), "val", two(head.docTotal()), "pos", pos(head, state), "rchrg", "N",
                    "inv_typ", "R", "itms", items);
            if (note) {
                m.put("ntty", "C");
            }
            return m;
        }).toList();
    }

    private static List<Map<String, Object>> byParty(List<Outward> lines, String kind, String state) {
        Map<String, List<Outward>> byGstin = new TreeMap<>();
        lines.forEach(l -> byGstin.computeIfAbsent(l.gstin(), k -> new ArrayList<>()).add(l));
        return byGstin.entrySet().stream()
                .map(e -> ordered("ctin", e.getKey(), kind, documents(e.getValue(), kind, state))).toList();
    }

    private static List<Map<String, Object>> byState(List<Outward> lines, String state) {
        Map<String, List<Outward>> byPos = new TreeMap<>();
        lines.forEach(l -> byPos.computeIfAbsent(pos(l, state), k -> new ArrayList<>()).add(l));
        return byPos.entrySet().stream()
                .map(e -> ordered("pos", e.getKey(), "inv", documents(e.getValue(), "inv", state))).toList();
    }

    private record SmallKey(boolean inter, String pos, BigDecimal rate) {
    }

    private static List<Map<String, Object>> small(List<Outward> lines, String state) {
        Map<SmallKey, TaxSum> groups = new LinkedHashMap<>();
        lines.forEach(l -> groups.computeIfAbsent(new SmallKey(l.igst().signum() > 0, pos(l, state), l.rate()),
                k -> new TaxSum()).add(l.note() ? -1 : 1, l.taxable(), l.igst(), l.cgst(), l.sgst(), null));
        return groups.entrySet().stream().map(e -> {
            Map<String, Object> m = ordered("sply_ty", e.getKey().inter() ? "INTER" : "INTRA", "pos", e.getKey().pos(),
                    "typ", "OE", "rt", e.getKey().rate());
            m.putAll(amounts(e.getValue()));
            return m;
        }).toList();
    }

    private static List<Map<String, Object>> nil(List<Outward> lines, String state) {
        Map<String, TaxSum> groups = new TreeMap<>();
        lines.forEach(l -> groups.computeIfAbsent((state != null && !pos(l, state).equals(state) ? "INTR" : "INTRA")
                + (l.gstin() == null ? "B2C" : "B2B"), k -> new TaxSum())
                .add(l.note() ? -1 : 1, l.taxable(), null, null, null, null));
        return groups.entrySet().stream().map(e -> ordered("sply_ty", e.getKey(), "nil_amt", two(e.getValue().taxable),
                "expt_amt", 0, "ngsup_amt", 0)).toList();
    }

    private record HsnKey(String hsn, BigDecimal rate) {
    }

    private static List<Map<String, Object>> hsn(List<Outward> lines) {
        Map<HsnKey, TaxSum> sums = new LinkedHashMap<>();
        Map<HsnKey, BigDecimal> qty = new LinkedHashMap<>();
        for (Outward l : lines) {
            if (l.hsn() == null) {
                continue;
            }
            HsnKey key = new HsnKey(l.hsn(), l.rate());
            int sign = l.note() ? -1 : 1;
            sums.computeIfAbsent(key, k -> new TaxSum()).add(sign, l.taxable(), l.igst(), l.cgst(), l.sgst(), null);
            qty.merge(key, TaxSum.zero(l.qty()).multiply(BigDecimal.valueOf(sign)), BigDecimal::add);
        }
        return numbered(sums.entrySet().stream().map(e -> {
            Map<String, Object> m = ordered("hsn_sc", e.getKey().hsn(), "uqc", "OTH", "qty", qty.get(e.getKey()), "rt",
                    e.getKey().rate());
            m.putAll(amounts(e.getValue()));
            return m;
        }).toList());
    }

    // ---------------------------------------------------------------- GSTR-3B

    private record Position(TaxSum outward, TaxSum nil, TaxSum reverse, TaxSum available, TaxSum blocked, BigDecimal cash) {
    }

    private Position position(UUID tenantId, UUID companyId, YearMonth month) {
        TaxSum outward = new TaxSum();
        TaxSum nil = new TaxSum();
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (Outward l : queries.outward(tenantId, companyId, month.atDay(1), month.atEndOfMonth())) {
            TaxSum into = l.rate() == null || l.rate().signum() == 0 ? nil : outward;
            into.add(l.note() ? -1 : 1, l.taxable(), l.igst(), l.cgst(), l.sgst(),
                    seen.add(l.docId()) ? l.cess() : null);
        }
        var credit = itc.totals(tenantId, companyId, month);
        TaxSum reverse = rcm.totals(tenantId, companyId, month.atDay(1), month.atEndOfMonth());
        // Reverse-charge tax is paid in cash and is also credit of the same month.
        credit.available().add(1, reverse.taxable, reverse.igst, reverse.cgst, reverse.sgst, null);
        TaxSum net = new TaxSum().add(1, null, credit.available().igst, credit.available().cgst,
                credit.available().sgst, credit.available().cess)
                .add(-1, null, credit.blocked().igst, credit.blocked().cgst, credit.blocked().sgst,
                        credit.blocked().cess);
        return new Position(outward, nil, reverse, credit.available(), credit.blocked(),
                cash(outward, net).add(reverse.tax()));
    }

    /**
     * Credit use in the legal order: IGST credit first (IGST, then CGST, then SGST), then CGST credit (CGST, IGST), then
     * SGST credit (SGST, IGST). CGST and SGST never offset each other. Returns what is left to pay in cash.
     */
    static BigDecimal cash(TaxSum due, TaxSum credit) {
        BigDecimal[] owe = { positive(due.igst), positive(due.cgst), positive(due.sgst) };
        use(owe, positive(credit.igst), 0, 1, 2);
        use(owe, positive(credit.cgst), 1, 0);
        use(owe, positive(credit.sgst), 2, 0);
        return owe[0].add(owe[1]).add(owe[2]).add(positive(due.cess.subtract(positive(credit.cess))));
    }

    private static void use(BigDecimal[] owe, BigDecimal credit, int... order) {
        for (int head : order) {
            BigDecimal used = owe[head].min(credit);
            owe[head] = owe[head].subtract(used);
            credit = credit.subtract(used);
        }
    }

    private static BigDecimal positive(BigDecimal v) {
        return v.signum() > 0 ? v : BigDecimal.ZERO;
    }

    private static Row3b row(String code, String label, TaxSum s) {
        return new Row3b(code, label, TaxSum.money(s.taxable), TaxSum.money(s.igst), TaxSum.money(s.cgst),
                TaxSum.money(s.sgst), TaxSum.money(s.cess));
    }

    @Transactional(readOnly = true)
    public Gstr3b gstr3b(String period, UUID companyId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        CompanyRegistration company = periods.company(companyId);
        Position p = position(tenantId, company.id(), GstPeriods.month(period));
        TaxSum net = new TaxSum().add(1, p.available().taxable, p.available().igst, p.available().cgst,
                p.available().sgst, p.available().cess)
                .add(-1, p.blocked().taxable, p.blocked().igst, p.blocked().cgst, p.blocked().sgst, p.blocked().cess);
        return new Gstr3b(period, periods.options(), company.id(), company.gstin(), List.of(
                row("3.1(a)", "Outward taxable supplies", p.outward()),
                row("3.1(c)", "Nil rated and exempt supplies", p.nil()),
                row("3.1(d)", "Inward supplies under reverse charge", p.reverse()),
                row("4(A)", "Input tax credit available", p.available()),
                row("4(B)", "Credit not to be taken", p.blocked()),
                row("4(C)", "Net input tax credit", net)),
                TaxSum.money(p.outward().tax()), TaxSum.money(net.tax()), TaxSum.money(p.cash()));
    }

    @Transactional
    public File exportGstr3b(String period, UUID companyId) {
        Gstr3b view = gstr3b(period, companyId);
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.GST_RETURN, view.companyId(),
                "Exported GSTR-3B for " + period));
        return new File("gstr3b-" + period + ".json", "application/json", json.writeValueAsBytes(
                ordered("gstin", view.gstin(), "period", period, "rows", view.rows(), "cashPayable",
                        view.cashPayable())));
    }

    // ---------------------------------------------------------------- summary and filing status

    @Transactional(readOnly = true)
    public Summary summary(String period, UUID companyId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        CompanyRegistration company = periods.company(companyId);
        YearMonth last = GstPeriods.month(period);
        List<Month> months = new ArrayList<>();
        for (int back = 0; back < TREND_MONTHS; back++) {
            YearMonth m = last.minusMonths(back);
            Position p = position(tenantId, company.id(), m);
            months.add(new Month(m.toString(), TaxSum.money(p.outward().tax()),
                    TaxSum.money(p.available().tax().subtract(p.blocked().tax())), TaxSum.money(p.cash()),
                    filed(tenantId, company.id(), m.toString(), "GSTR1"),
                    filed(tenantId, company.id(), m.toString(), "GSTR3B")));
        }
        return new Summary(periods.options(), company.id(), company.gstin(), months);
    }

    private LocalDate filed(UUID tenantId, UUID companyId, String period, String type) {
        return jdbc.query("""
                select filed_on from gst_filing_status
                 where tenant_id = ? and company_id = ? and period = ? and return_type = ?""",
                rs -> rs.next() ? rs.getObject(1, LocalDate.class) : null, tenantId, companyId, period, type);
    }

    /** Records that the user filed on the portal. */
    @Transactional
    public Summary recordFiling(Filing in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        CompanyRegistration company = periods.company(in.companyId());
        if (!GstPeriods.month(in.period()).atEndOfMonth().isBefore(in.filedOn())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAXATION_FILING_DATE",
                    "The filing date is after the month ends.").setProperty("field", "filedOn");
        }
        jdbc.update("""
                insert into gst_filing_status (tenant_id, company_id, period, return_type, filed_on, arn, created_by)
                values (?, ?, ?, ?, ?, ?, ?)
                on conflict (tenant_id, company_id, period, return_type)
                do update set filed_on = excluded.filed_on, arn = excluded.arn""",
                tenantId, company.id(), in.period(), in.returnType(), Date.valueOf(in.filedOn()),
                in.arn() == null || in.arn().isBlank() ? null : in.arn().strip(), TenantContext.userId().orElse(null));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GST_RETURN, company.id(),
                "Recorded " + in.returnType() + " for " + in.period() + " as filed"));
        return summary(in.period(), company.id());
    }
}
