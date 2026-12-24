package com.setupsworks.marunthagam.modules.taxation.service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnQueries;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnQueries.Inward;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** GST-10: the input tax credit register from posted purchases, with the credit the user says not to take. */
@Service
public class ItcService {

    @Schema(name = "ItcRow")
    public record Row(UUID invoiceId, boolean note, String invoiceNo, LocalDate date, String gstin, String supplier,
            String taxable, String tax, boolean eligible, String reason) {
    }

    @Schema(name = "ItcRegister")
    public record Register(String period, List<GstPeriods.Company> companies, UUID companyId, List<Row> items,
            String available, String blocked) {
    }

    @Schema(name = "ItcBlockRequest")
    public record Block(@NotNull UUID invoiceId, @Size(max = 200) String reason) {
    }

    record Totals(TaxSum available, TaxSum blocked) {
    }

    private record Document(Inward head, TaxSum sum) {
    }

    private final GstReturnQueries queries;
    private final GstPeriods periods;
    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;

    ItcService(GstReturnQueries queries, GstPeriods periods, JdbcTemplate jdbc, PermissionChecker permissions,
            AuditRecorder audit) {
        this.queries = queries;
        this.periods = periods;
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
    }

    /** One entry per purchase or note; a note's amounts are negative. */
    private List<Document> documents(UUID tenantId, UUID companyId, YearMonth month) {
        Map<String, Document> out = new LinkedHashMap<>();
        for (Inward l : queries.inward(tenantId, companyId, month.atDay(1), month.atEndOfMonth())) {
            String key = l.note() + "|" + l.invoiceNo() + "|" + l.invoiceId();
            Document d = out.get(key);
            boolean first = d == null;
            if (first) {
                d = new Document(l, new TaxSum());
                out.put(key, d);
            }
            d.sum().add(l.note() ? -1 : 1, l.taxable(), l.igst(), l.cgst(), l.sgst(), first ? l.cess() : null);
        }
        return new ArrayList<>(out.values());
    }

    private Map<UUID, String> blocks(UUID tenantId) {
        Map<UUID, String> out = new java.util.HashMap<>();
        jdbc.query("select purchase_invoice_id, reason from gst_itc_block where tenant_id = ?",
                rs -> {
                    out.put(rs.getObject(1, UUID.class), rs.getString(2));
                }, tenantId);
        return out;
    }

    /** Credit needs a registered supplier; a blocked purchase (and its returns) is taken out. */
    private static String why(Document d, Map<UUID, String> blocks) {
        if (!d.head().inputCredit()) {
            return "No input tax credit: composition or unregistered company";
        }
        if (d.head().gstin() == null || d.head().gstin().isBlank()) {
            return "Supplier has no GSTIN";
        }
        return d.head().invoiceId() == null ? null : blocks.get(d.head().invoiceId());
    }

    Totals totals(UUID tenantId, UUID companyId, YearMonth month) {
        Map<UUID, String> blocks = blocks(tenantId);
        TaxSum available = new TaxSum();
        TaxSum blocked = new TaxSum();
        for (Document d : documents(tenantId, companyId, month)) {
            TaxSum s = d.sum();
            available.add(1, s.taxable, s.igst, s.cgst, s.sgst, s.cess);
            if (why(d, blocks) != null) {
                blocked.add(1, s.taxable, s.igst, s.cgst, s.sgst, s.cess);
            }
        }
        return new Totals(available, blocked);
    }

    @Transactional(readOnly = true)
    public Register register(String period, UUID companyId) {
        permissions.require(GstReturnService.VIEW);
        return read(TenantContext.requireTenantId(), period, periods.company(companyId).id());
    }

    private Register read(UUID tenantId, String period, UUID companyId) {
        YearMonth month = GstPeriods.month(period);
        Map<UUID, String> blocks = blocks(tenantId);
        List<Row> rows = documents(tenantId, companyId, month).stream().map(d -> {
            String reason = why(d, blocks);
            Inward h = d.head();
            return new Row(h.invoiceId(), h.note(), h.invoiceNo(), h.date(), h.gstin(), h.supplier(),
                    TaxSum.money(d.sum().taxable), TaxSum.money(d.sum().tax()), reason == null, reason);
        }).toList();
        Totals t = totals(tenantId, companyId, month);
        return new Register(period, periods.options(), companyId, rows,
                TaxSum.money(t.available().tax().subtract(t.blocked().tax())), TaxSum.money(t.blocked().tax()));
    }

    /** A blank reason gives the credit back. */
    @Transactional
    public Register block(String period, UUID companyId, Block in) {
        permissions.require(GstReturnService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (jdbc.queryForObject("select count(*) from purchase_invoice where tenant_id = ? and id = ?", Long.class,
                tenantId, in.invoiceId()) == 0) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "TAXATION_PURCHASE_NOT_FOUND",
                    "We couldn’t find that purchase.");
        }
        if (in.reason() == null || in.reason().isBlank()) {
            jdbc.update("delete from gst_itc_block where tenant_id = ? and purchase_invoice_id = ?", tenantId,
                    in.invoiceId());
        } else {
            jdbc.update("""
                    insert into gst_itc_block (tenant_id, purchase_invoice_id, reason, created_by)
                    values (?, ?, ?, ?)
                    on conflict (tenant_id, purchase_invoice_id) do update set reason = excluded.reason""",
                    tenantId, in.invoiceId(), in.reason().strip(), TenantContext.userId().orElse(null));
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GST_RETURN, in.invoiceId(),
                "Changed whether input tax credit is taken on a purchase"));
        return read(tenantId, period, periods.company(companyId).id());
    }
}
