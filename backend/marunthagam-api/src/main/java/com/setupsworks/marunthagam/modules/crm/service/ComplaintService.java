package com.setupsworks.marunthagam.modules.crm.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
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

/** CRM-02: the complaint register. */
@Service
public class ComplaintService {

    public static final String VIEW = "crm.complaint.view";
    public static final String MANAGE = "crm.complaint.manage";

    @Schema(name = "Complaint")
    public record View(UUID id, int number, String typeCode, String typeLabel, UUID partyId, String complainant,
            String billNo, String details, String status, String ownerName, LocalDate dueDate, String resolution,
            long version) {
    }

    @Schema(name = "ComplaintType")
    public record Type(String code, String label) {
    }

    @Schema(name = "ComplaintBook")
    public record Book(List<View> items, List<Type> types) {
    }

    @Schema(name = "ComplaintRequest")
    public record Save(@NotNull UUID id, @NotBlank String typeCode, UUID partyId,
            @NotBlank @Size(max = 200) String complainant, @Size(max = 40) String billNo,
            @NotBlank @Size(max = 1000) String details, @NotBlank String status, @Size(max = 100) String ownerName,
            LocalDate dueDate, @Size(max = 1000) String resolution, long version) {
    }

    private static final RowMapper<View> ROW = (rs, i) -> new View(rs.getObject("id", UUID.class),
            rs.getInt("doc_no"), rs.getString("type_code"), rs.getString("label"),
            rs.getObject("party_id", UUID.class), rs.getString("complainant"), rs.getString("bill_no"),
            rs.getString("details"), rs.getString("status"), rs.getString("owner_name"),
            rs.getObject("due_date", LocalDate.class), rs.getString("resolution"), rs.getLong("version"));

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ComplaintService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Book book() {
        permissions.require(VIEW);
        return read(TenantContext.requireTenantId());
    }

    private Book read(UUID tenantId) {
        return new Book(
                jdbc.query("""
                        select c.*, t.label from complaint c join complaint_type t on t.code = c.type_code
                         where c.tenant_id = ? order by (c.status = 'RESOLVED'), c.doc_no desc limit 500""", ROW,
                        tenantId),
                jdbc.query("select code, label from complaint_type order by sort_order",
                        (rs, i) -> new Type(rs.getString("code"), rs.getString("label"))));
    }

    /** Version -1 logs a new complaint (a repeat with the same id is harmless); otherwise it changes that version. */
    @Transactional
    public Book save(Save in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        if (!List.of("OPEN", "IN_PROGRESS", "RESOLVED").contains(in.status())) {
            throw bad("CRM_COMPLAINT_STATUS", "Choose a status.", "status");
        }
        if (jdbc.queryForObject("select count(*) from complaint_type where code = ?", Long.class, in.typeCode()) == 0) {
            throw bad("CRM_COMPLAINT_TYPE", "Choose what went wrong.", "typeCode");
        }
        String resolution = blankToNull(in.resolution());
        if ("RESOLVED".equals(in.status()) && resolution == null) {
            throw bad("CRM_COMPLAINT_RESOLUTION", "Say how it was resolved.", "resolution");
        }
        if (in.partyId() != null && jdbc.queryForObject(
                "select count(*) from party where tenant_id = ? and id = ? and party_type in ('CUSTOMER', 'RETAILER')",
                Long.class, tenantId, in.partyId()) == 0) {
            throw bad("CRM_CUSTOMER_NOT_FOUND", "We couldn’t find that customer.", "complainant");
        }
        String billNo = blankToNull(in.billNo());
        UUID invoiceId = null;
        if (billNo != null) {
            invoiceId = jdbc.query("""
                    select id from sales_invoice where tenant_id = ? and lower(doc_no) = lower(?)
                     order by doc_date desc limit 1""", (rs, i) -> rs.getObject("id", UUID.class), tenantId, billNo)
                    .stream().findFirst()
                    .orElseThrow(() -> bad("CRM_COMPLAINT_BILL", "No bill has that number.", "billNo"));
        }
        Timestamp now = Timestamp.from(clock.instant());
        if (in.version() < 0) {
            jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "complaint:" + tenantId);
            if (jdbc.queryForObject("select count(*) from complaint where tenant_id = ? and id = ?", Long.class,
                    tenantId, in.id()) > 0) {
                return read(tenantId);
            }
            jdbc.update("""
                    insert into complaint (id, tenant_id, doc_no, type_code, party_id, complainant, bill_no,
                        invoice_id, details, status, owner_name, due_date, resolution, created_at, created_by,
                        updated_at, updated_by)
                    select ?, ?, coalesce(max(doc_no), 0) + 1, ?, ?, ?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?, ?, ?
                      from complaint where tenant_id = ?""",
                    in.id(), tenantId, in.typeCode(), in.partyId(), in.complainant().strip(), billNo, invoiceId,
                    in.details().strip(), in.status(), blankToNull(in.ownerName()), in.dueDate(), resolution, now, by,
                    now, by, tenantId);
        } else if (jdbc.update("""
                update complaint set type_code = ?, party_id = ?, complainant = ?, bill_no = ?, invoice_id = ?,
                    details = ?, status = ?, owner_name = ?, due_date = ?::date, resolution = ?, updated_at = ?,
                    updated_by = ?, version = version + 1
                 where tenant_id = ? and id = ? and version = ?""",
                in.typeCode(), in.partyId(), in.complainant().strip(), billNo, invoiceId, in.details().strip(),
                in.status(), blankToNull(in.ownerName()), in.dueDate(), resolution, now, by, tenantId, in.id(),
                in.version()) == 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Try again.");
        }
        audit.record(AuditEvent.of(in.version() < 0 ? AuditAction.CREATE : AuditAction.UPDATE, AuditEntity.COMPLAINT,
                in.id(), (in.version() < 0 ? "Logged a complaint" : "Updated a complaint") + " (" + in.status() + ")"));
        return read(tenantId);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.strip();
    }

    private static MarunthagamException bad(String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
        e.setProperty("field", field);
        return e;
    }
}
