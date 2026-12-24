package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnQueries;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** GST-05: purchases in the books against the supplier invoices in GSTR-2B. */
@Service
public class Gstr2bService {

    @Schema(name = "Gstr2bLine")
    public record Line(@NotBlank @Pattern(regexp = "[0-9]{2}[A-Z0-9]{13}") String gstin, @Size(max = 200) String name,
            @NotBlank @Size(max = 40) String invoiceNo, LocalDate invoiceDate, @NotNull @Schema(type = "string") BigDecimal taxable,
            @NotNull @Schema(type = "string") BigDecimal tax) {
    }

    @Schema(name = "Gstr2bImportRequest")
    public record Import(@NotNull @Size(min = 1, max = 5000) List<@Valid Line> lines) {
    }

    @Schema(name = "ReconciliationRow")
    public record Row(String status, String gstin, String supplier, String invoiceNo, String booksTax,
            String portalTax) {
    }

    @Schema(name = "Reconciliation")
    public record Result(String period, List<GstPeriods.Company> companies, UUID companyId, boolean imported,
            long matched, long mismatched, long onlyPortal, long onlyBooks, List<Row> items) {
    }

    private record Side(String gstin, String supplier, String invoiceNo, BigDecimal tax) {
    }

    private final JdbcTemplate jdbc;
    private final GstReturnQueries queries;
    private final GstPeriods periods;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ImsService ims;
    private final BigDecimal tolerance;

    Gstr2bService(JdbcTemplate jdbc, GstReturnQueries queries, GstPeriods periods, PermissionChecker permissions,
            AuditRecorder audit, ImsService ims, @Value("${meno.gst.2b-tolerance:1.00}") BigDecimal tolerance) {
        this.ims = ims;
        this.jdbc = jdbc;
        this.queries = queries;
        this.periods = periods;
        this.permissions = permissions;
        this.audit = audit;
        this.tolerance = tolerance;
    }

    @Transactional(readOnly = true)
    public Result reconcile(String period, UUID companyId) {
        permissions.require(GstReturnService.VIEW);
        return read(TenantContext.requireTenantId(), period, periods.company(companyId).id());
    }

    /** A second import of a month replaces the first. */
    @Transactional
    public Result importLines(String period, UUID companyId, Import in) {
        permissions.require(GstReturnService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID company = periods.company(companyId).id();
        String month = GstPeriods.month(period).toString();
        jdbc.update("delete from gst_2b_invoice where tenant_id = ? and company_id = ? and period = ?", tenantId,
                company, month);
        UUID by = TenantContext.userId().orElse(null);
        jdbc.batchUpdate("""
                insert into gst_2b_invoice (id, tenant_id, company_id, period, supplier_gstin, supplier_name,
                    invoice_no, invoice_date, taxable, tax, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                in.lines().stream().map(l -> new Object[] { UUID.randomUUID(), tenantId, company, month, l.gstin(),
                        l.name(), l.invoiceNo().strip(), l.invoiceDate(), l.taxable(), l.tax(), by }).toList());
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

    private Result read(UUID tenantId, String period, UUID companyId) {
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
        jdbc.query("""
                select supplier_gstin, supplier_name, invoice_no, tax from gst_2b_invoice
                 where tenant_id = ? and company_id = ? and period = ?""", rs -> {
                    portal.merge(key(rs.getString(1), rs.getString(3)),
                            new Side(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4)),
                            (a, b) -> new Side(a.gstin(), a.supplier(), a.invoiceNo(), a.tax().add(b.tax())));
                }, tenantId, companyId, month.toString());
        var actions = ims.actions(tenantId, companyId, month.toString());
        List<Row> rows = new ArrayList<>();
        books.forEach((k, b) -> {
            Side p = portal.get(k);
            String status = p == null ? "ONLY_BOOKS"
                    : b.tax().subtract(p.tax()).abs().compareTo(tolerance) <= 0 ? "MATCHED" : "MISMATCH";
            String[] action = actions.get(k);
            if (p != null && action != null && !"ACCEPTED".equals(action[0])) {
                status = action[0];
            }
            rows.add(new Row(status, b.gstin(), b.supplier(), b.invoiceNo(), TaxSum.money(b.tax()),
                    p == null ? null : TaxSum.money(p.tax())));
        });
        portal.forEach((k, p) -> {
            if (!books.containsKey(k)) {
                rows.add(new Row("ONLY_PORTAL", p.gstin(), p.supplier(), p.invoiceNo(), null, TaxSum.money(p.tax())));
            }
        });
        rows.sort(java.util.Comparator.comparing((Row r) -> r.status().equals("MATCHED")).thenComparing(Row::gstin));
        return new Result(period, periods.options(), companyId, !portal.isEmpty(), count(rows, "MATCHED"),
                count(rows, "MISMATCH"), count(rows, "ONLY_PORTAL"), count(rows, "ONLY_BOOKS"), rows);
    }

    private static long count(List<Row> rows, String status) {
        return rows.stream().filter(r -> r.status().equals(status)).count();
    }
}
