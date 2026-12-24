package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.api.RcmPosted;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** GST-12: inward supplies taxed under reverse charge, with a self-invoice and the liability posted to the books. */
@Service
public class RcmService {

    @Schema(name = "RcmRequest")
    public record Request(@NotNull UUID id, @NotNull UUID branchId, @NotNull @PastOrPresent LocalDate docDate,
            @NotBlank @Size(max = 200) String supplierName,
            @Pattern(regexp = "|[0-9]{2}[A-Z0-9]{13}") String supplierGstin,
            @NotBlank @Size(max = 200) String description,
            @NotBlank @Pattern(regexp = "[0-9]{4,8}") String hsnSac, boolean interState,
            @Schema(type = "string") @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal taxable,
            @Schema(type = "string") @NotNull @DecimalMin("0.001") @DecimalMax("100") BigDecimal gstRate) {
    }

    @Schema(name = "RcmCancelRequest")
    public record Cancel(@NotBlank @Size(max = 200) String reason) {
    }

    @Schema(name = "RcmSupply")
    public record Supply(UUID id, String docNo, LocalDate docDate, String supplierName, String supplierGstin,
            String description, String hsnSac, String taxable, String gstRate, String cgst, String sgst, String igst,
            String status, String cancelReason) {
    }

    @Schema(name = "RcmBranch")
    public record Branch(UUID id, String name) {
    }

    @Schema(name = "RcmRegister")
    public record Register(String period, List<GstPeriods.Company> companies, UUID companyId, List<Branch> branches,
            List<Supply> items, String taxable, String tax) {
    }

    private final JdbcTemplate jdbc;
    private final GstPeriods periods;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;

    private final com.setupsworks.marunthagam.modules.tenancy.api.InputTaxCredit inputCredit;
    RcmService(JdbcTemplate jdbc, GstPeriods periods, PermissionChecker permissions, AuditRecorder audit,
            ApplicationEventPublisher events,
            com.setupsworks.marunthagam.modules.tenancy.api.InputTaxCredit inputCredit) {
        this.inputCredit = inputCredit;
        this.jdbc = jdbc;
        this.periods = periods;
        this.permissions = permissions;
        this.audit = audit;
        this.events = events;
    }

    /** Posted supplies of the dates, for GSTR-3B and GSTR-9. */
    record Line(String gstin, String supplier, BigDecimal rate, BigDecimal taxable, BigDecimal igst, BigDecimal cgst,
            BigDecimal sgst) {
    }

    List<Line> lines(UUID tenantId, UUID companyId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                select supplier_gstin, supplier_name, gst_rate, taxable, igst, cgst, sgst from gst_rcm_supply
                 where tenant_id = ? and company_id = ? and status = 'POSTED' and doc_date between ? and ?
                 order by doc_date, seq""",
                (rs, i) -> new Line(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4),
                        rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7)),
                tenantId, companyId, from, to);
    }

    TaxSum totals(UUID tenantId, UUID companyId, LocalDate from, LocalDate to) {
        TaxSum sum = new TaxSum();
        jdbc.query("""
                select taxable, igst, cgst, sgst from gst_rcm_supply
                 where tenant_id = ? and company_id = ? and status = 'POSTED' and doc_date between ? and ?""",
                rs -> {
                    sum.add(1, rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), null);
                }, tenantId, companyId, from, to);
        return sum;
    }

    @Transactional(readOnly = true)
    public Register register(String period, UUID companyId) {
        permissions.require(GstReturnService.VIEW);
        return read(TenantContext.requireTenantId(), period, periods.company(companyId).id());
    }

    private Register read(UUID tenantId, String period, UUID companyId) {
        YearMonth month = GstPeriods.month(period);
        List<Supply> items = jdbc.query("""
                select * from gst_rcm_supply where tenant_id = ? and company_id = ? and doc_date between ? and ?
                 order by doc_date desc, seq desc""",
                (rs, i) -> new Supply(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                        rs.getObject("doc_date", LocalDate.class), rs.getString("supplier_name"),
                        rs.getString("supplier_gstin"), rs.getString("description"), rs.getString("hsn_sac"),
                        TaxSum.money(rs.getBigDecimal("taxable")), rs.getBigDecimal("gst_rate").stripTrailingZeros()
                                .toPlainString(),
                        TaxSum.money(rs.getBigDecimal("cgst")), TaxSum.money(rs.getBigDecimal("sgst")),
                        TaxSum.money(rs.getBigDecimal("igst")), rs.getString("status"),
                        rs.getString("cancel_reason")),
                tenantId, companyId, month.atDay(1), month.atEndOfMonth());
        TaxSum sum = totals(tenantId, companyId, month.atDay(1), month.atEndOfMonth());
        List<Branch> branches = jdbc.query("select id, name from branch where tenant_id = ? and company_id = ? order by name",
                (rs, i) -> new Branch(rs.getObject(1, UUID.class), rs.getString(2)), tenantId, companyId);
        return new Register(period, periods.options(), companyId, branches, items, TaxSum.money(sum.taxable),
                TaxSum.money(sum.tax()));
    }

    private Map<String, Object> find(UUID tenantId, UUID id) {
        return jdbc.queryForList("select * from gst_rcm_supply where tenant_id = ? and id = ? for update", tenantId, id)
                .stream().findFirst().orElse(null);
    }

    /** The client's id makes a repeated post return the first document. */
    @Transactional
    public Register post(Request in) {
        permissions.require(GstReturnService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID companyId = jdbc.query("select company_id from branch where tenant_id = ? and id = ?",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, in.branchId());
        if (companyId == null) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "TAXATION_BRANCH_NOT_FOUND", "We couldn’t find that branch.")
                    .setProperty("field", "branchId");
        }
        String period = YearMonth.from(in.docDate()).toString();
        if (find(tenantId, in.id()) != null) {
            return read(tenantId, period, companyId);
        }
        int start = in.docDate().getMonthValue() >= 4 ? in.docDate().getYear() : in.docDate().getYear() - 1;
        String fy = start + "-" + String.format("%02d", (start + 1) % 100);
        jdbc.query("select pg_advisory_xact_lock(hashtext(?))", rs -> null, tenantId + ":rcm:" + companyId + fy);
        int seq = jdbc.queryForObject(
                "select coalesce(max(seq), 0) + 1 from gst_rcm_supply where tenant_id = ? and company_id = ? and fy = ?",
                Integer.class, tenantId, companyId, fy);
        String docNo = "RCM/" + fy + "/" + String.format("%04d", seq);
        BigDecimal half = in.gstRate().divide(BigDecimal.valueOf(200));
        BigDecimal igst = in.interState() ? in.taxable().multiply(half.multiply(BigDecimal.valueOf(2)))
                .setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        BigDecimal cgst = in.interState() ? BigDecimal.ZERO
                : in.taxable().multiply(half).setScale(2, RoundingMode.HALF_UP);
        boolean credit = inputCredit.claims(tenantId, in.branchId());
        jdbc.update("""
                insert into gst_rcm_supply (id, tenant_id, branch_id, company_id, fy, seq, doc_no, doc_date,
                    supplier_name, supplier_gstin, description, hsn_sac, inter_state, taxable, gst_rate, cgst, sgst,
                    igst, created_by, input_credit)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                in.id(), tenantId, in.branchId(), companyId, fy, seq, docNo, in.docDate(), in.supplierName().strip(),
                in.supplierGstin() == null || in.supplierGstin().isBlank() ? null : in.supplierGstin(),
                in.description().strip(), in.hsnSac(), in.interState(), in.taxable(), in.gstRate(), cgst, cgst, igst,
                TenantContext.userId().orElse(null), credit);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GST_RETURN, in.id(), "Posted self-invoice " + docNo));
        events.publishEvent(new RcmPosted(tenantId, in.branchId(), in.id(), docNo, in.docDate(), cgst, cgst, igst,
                false, credit));
        return read(tenantId, period, companyId);
    }

    /** A posted self-invoice is never edited: it is cancelled and its voucher reversed. */
    @Transactional
    public Register cancel(UUID id, Cancel in) {
        permissions.require(GstReturnService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Map<String, Object> row = find(tenantId, id);
        if (row == null) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "TAXATION_RCM_NOT_FOUND", "We couldn’t find that self-invoice.");
        }
        LocalDate date = ((java.sql.Date) row.get("doc_date")).toLocalDate();
        if ("POSTED".equals(row.get("status"))) {
            jdbc.update("""
                    update gst_rcm_supply set status = 'CANCELLED', cancel_reason = ?, cancelled_at = now()
                     where tenant_id = ? and id = ?""", in.reason().strip(), tenantId, id);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GST_RETURN, id,
                    "Cancelled self-invoice " + row.get("doc_no")));
            events.publishEvent(new RcmPosted(tenantId, (UUID) row.get("branch_id"), id, (String) row.get("doc_no"),
                    date, (BigDecimal) row.get("cgst"), (BigDecimal) row.get("sgst"), (BigDecimal) row.get("igst"),
                    true, (Boolean) row.get("input_credit")));
        }
        return read(tenantId, YearMonth.from(date).toString(), (UUID) row.get("company_id"));
    }
}
