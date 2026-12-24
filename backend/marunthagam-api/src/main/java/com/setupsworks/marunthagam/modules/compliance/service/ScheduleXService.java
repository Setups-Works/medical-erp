package com.setupsworks.marunthagam.modules.compliance.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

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
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * CMP-02: the duplicate copy of each Schedule X prescription (where it is filed and how long it is kept) and the
 * receipts side of the register. No patient data here, so reading it opens no access log.
 */
@Service
public class ScheduleXService {

    private static final String VIEW = "compliance.register.view";
    private static final String MANAGE = "compliance.register.manage";

    @Schema(name = "ScheduleXCopy")
    public record Copy(UUID prescriptionId, String rxNumber, LocalDate rxDate, String invoiceNumber, String doctorName,
            String fileReference, LocalDate retainUntil) {
    }

    @Schema(name = "ScheduleXReceipt")
    public record Receipt(LocalDate date, String supplier, String invoiceNumber, String drugName, String batchNo,
            BigDecimal quantity) {
    }

    @Schema(name = "ScheduleXRecords")
    public record Records(long missing, List<Copy> copies, List<Receipt> receipts) {
    }

    @Schema(name = "ScheduleXCopyRequest")
    public record CopyRequest(@NotNull UUID prescriptionId, @NotBlank @Size(max = 80) String fileReference) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final int retentionYears;

    ScheduleXService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit,
            @Value("${meno.compliance.schedule-x.retention-years:2}") int retentionYears) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.retentionYears = retentionYears;
    }

    @Transactional(readOnly = true)
    public Records records() {
        permissions.require(VIEW);
        return read(TenantContext.requireTenantId());
    }

    private Records read(UUID tenantId) {
        List<Copy> copies = jdbc.query("""
                select p.id, p.rx_number, p.rx_date, p.invoice_number_snapshot, p.doctor_name_snapshot,
                       c.file_reference, c.retain_until
                  from prescription p
                  left join schedule_x_copy c on c.tenant_id = p.tenant_id and c.prescription_id = p.id
                 where p.tenant_id = ? and upper(p.schedule_code) = 'X'
                 order by (c.prescription_id is not null), p.rx_date desc nulls last limit 500""",
                (rs, i) -> new Copy(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, LocalDate.class),
                        rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class)),
                tenantId);
        List<Receipt> receipts = jdbc.query("""
                select h.doc_date, s.name, h.supplier_invoice_no, i.name, l.batch_no, l.qty + coalesce(l.free_qty, 0)
                  from purchase_line l
                  join purchase_invoice h on h.id = l.invoice_id and h.tenant_id = l.tenant_id and h.status = 'POSTED'
                  join item i on i.id = l.item_id and i.tenant_id = l.tenant_id and upper(i.schedule) = 'X'
                  join party s on s.id = h.party_id and s.tenant_id = h.tenant_id
                 where l.tenant_id = ? order by h.doc_date desc limit 500""",
                (rs, i) -> new Receipt(rs.getObject(1, LocalDate.class), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getBigDecimal(6)),
                tenantId);
        return new Records(copies.stream().filter(c -> c.fileReference() == null).count(), copies, receipts);
    }

    /** Recorded once; it is evidence, so it is never changed. */
    @Transactional
    public Records keepCopy(CopyRequest in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var rows = jdbc.queryForList("""
                select coalesce(rx_date, created_at::date) as day, retention_years from prescription
                 where tenant_id = ? and id = ? and upper(schedule_code) = 'X'""", tenantId, in.prescriptionId());
        if (rows.isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_PRESCRIPTION_NOT_FOUND",
                    "We couldn’t find that Schedule X prescription.");
        }
        LocalDate day = ((java.sql.Date) rows.getFirst().get("day")).toLocalDate();
        Number set = (Number) rows.getFirst().get("retention_years");
        int years = Math.max(set == null ? 0 : set.intValue(), retentionYears);
        int added = jdbc.update("""
                insert into schedule_x_copy (tenant_id, prescription_id, file_reference, retain_until, created_by)
                values (?, ?, ?, ?, ?) on conflict do nothing""", tenantId, in.prescriptionId(),
                in.fileReference().strip(), day.plusYears(years), TenantContext.userId().orElse(null));
        if (added > 0) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SCHEDULE_X_COPY, in.prescriptionId(),
                    "Recorded the retained Schedule X prescription copy"));
        }
        return read(tenantId);
    }
}
