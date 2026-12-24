package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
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
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** GST-14: accept, reject or keep pending the supplier invoices imported from GSTR-2B. Nothing is sent to GSTN. */
@Service
public class ImsService {

    @Schema(name = "ImsRow")
    public record Row(String gstin, String supplier, String invoiceNo, LocalDate invoiceDate, String taxable,
            String tax, String action, String remarks) {
    }

    @Schema(name = "ImsRegister")
    public record Register(String period, List<GstPeriods.Company> companies, UUID companyId, List<Row> items) {
    }

    @Schema(name = "ImsActionRequest")
    public record Action(@NotBlank @Pattern(regexp = "[0-9]{2}[A-Z0-9]{13}") String gstin,
            @NotBlank @Size(max = 40) String invoiceNo,
            @NotNull @Pattern(regexp = "NONE|ACCEPTED|REJECTED|PENDING") String action,
            @Size(max = 200) String remarks) {
    }

    private final JdbcTemplate jdbc;
    private final GstPeriods periods;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;

    ImsService(JdbcTemplate jdbc, GstPeriods periods, PermissionChecker permissions, AuditRecorder audit) {
        this.jdbc = jdbc;
        this.periods = periods;
        this.permissions = permissions;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Register register(String period, UUID companyId) {
        permissions.require(GstReturnService.VIEW);
        return read(TenantContext.requireTenantId(), GstPeriods.month(period).toString(),
                periods.company(companyId).id());
    }

    /** The action recorded for each supplier invoice of a month, keyed like the reconciliation. */
    java.util.Map<String, String[]> actions(UUID tenantId, UUID companyId, String period) {
        java.util.Map<String, String[]> out = new java.util.HashMap<>();
        jdbc.query("""
                select supplier_gstin, invoice_key, action, remarks from gst_ims_action
                 where tenant_id = ? and company_id = ? and period = ?""",
                rs -> {
                    out.put(rs.getString(1) + "|" + rs.getString(2), new String[] { rs.getString(3), rs.getString(4) });
                }, tenantId, companyId, period);
        return out;
    }

    private Register read(UUID tenantId, String period, UUID companyId) {
        var actions = actions(tenantId, companyId, period);
        List<Row> rows = jdbc.query("""
                select supplier_gstin, supplier_name, invoice_no, invoice_date, taxable, tax from gst_2b_invoice
                 where tenant_id = ? and company_id = ? and period = ? order by supplier_gstin, invoice_no""",
                (rs, i) -> {
                    String[] a = actions.get(Gstr2bService.key(rs.getString(1), rs.getString(3)));
                    return new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class),
                            TaxSum.money(rs.getBigDecimal(5)), TaxSum.money(rs.getBigDecimal(6)),
                            a == null ? "NONE" : a[0], a == null ? null : a[1]);
                }, tenantId, companyId, period);
        return new Register(period, periods.options(), companyId, rows);
    }

    @Transactional
    public Register act(String period, UUID companyId, Action in) {
        permissions.require(GstReturnService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID company = periods.company(companyId).id();
        String month = GstPeriods.month(period).toString();
        String key = Gstr2bService.key(in.gstin(), in.invoiceNo());
        String number = key.substring(key.indexOf('|') + 1);
        String remarks = in.remarks() == null || in.remarks().isBlank() ? null : in.remarks().strip();
        if ("REJECTED".equals(in.action()) && remarks == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAXATION_IMS_REMARKS", "Say why you are rejecting it.")
                    .setProperty("field", "remarks");
        }
        boolean known = jdbc.queryForList(
                "select invoice_no from gst_2b_invoice where tenant_id = ? and company_id = ? and period = ? and supplier_gstin = ?",
                String.class, tenantId, company, month, in.gstin()).stream()
                .anyMatch(n -> Gstr2bService.key(in.gstin(), n).equals(key));
        if (!known) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "TAXATION_IMS_NOT_FOUND", "That invoice isn’t in this month’s import.");
        }
        if ("NONE".equals(in.action())) {
            jdbc.update("""
                    delete from gst_ims_action where tenant_id = ? and company_id = ? and period = ?
                       and supplier_gstin = ? and invoice_key = ?""", tenantId, company, month, in.gstin(), number);
        } else {
            jdbc.update("""
                    insert into gst_ims_action (tenant_id, company_id, period, supplier_gstin, invoice_key, action,
                        remarks, updated_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?)
                    on conflict (tenant_id, company_id, period, supplier_gstin, invoice_key)
                    do update set action = excluded.action, remarks = excluded.remarks, updated_at = now(),
                        updated_by = excluded.updated_by""",
                    tenantId, company, month, in.gstin(), number, in.action(), remarks,
                    TenantContext.userId().orElse(null));
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GST_RETURN, company,
                "IMS " + in.action() + " on " + in.invoiceNo()));
        return read(tenantId, month, company);
    }
}
