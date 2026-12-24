package com.setupsworks.marunthagam.modules.compliance.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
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

/**
 * CMP-10: every movement in and out of restricted medicines with the running balance per branch, read from the stock
 * ledger. Which schedules are restricted is configuration.
 */
@Service
public class ControlledStockService {

    private static final String VIEW = "compliance.register.view";
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final int LIMIT = 2000;

    @Schema(name = "ControlledStockRow")
    public record Row(LocalDate date, String branch, String item, String schedule, String batchNo, String type,
            String docNo, BigDecimal inward, BigDecimal outward, BigDecimal balance) {
    }

    @Schema(name = "ControlledStock")
    public record Register(List<String> schedules, LocalDate from, LocalDate to, boolean truncated, List<Row> items) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final List<String> schedules;

    ControlledStockService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit,
            @Value("${meno.compliance.controlled.schedules:H1,X}") List<String> schedules) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.schedules = schedules;
    }

    /** The balance is worked out over all history, then the dates are cut, so the first row carries the opening stock. */
    @Transactional(readOnly = true)
    public Register register(LocalDate from, LocalDate to, String schedule) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate end = to == null ? LocalDate.now(ZONE) : to;
        LocalDate start = from == null ? end.minusDays(30) : from;
        if (start.isAfter(end)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_DATE_RANGE_INVALID",
                    "The start date is after the end date.").setProperty("field", "from");
        }
        List<String> wanted = schedule == null || schedule.isBlank() ? schedules : List.of(schedule.strip());
        if (!schedules.containsAll(wanted)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_REGISTER_SCHEDULE_INVALID",
                    "Choose a restricted schedule.").setProperty("field", "schedule");
        }
        String marks = String.join(",", java.util.Collections.nCopies(wanted.size(), "?"));
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.addAll(wanted);
        args.add(Timestamp.from(start.atStartOfDay(ZONE).toInstant()));
        args.add(Timestamp.from(end.plusDays(1).atStartOfDay(ZONE).toInstant()));
        args.add(LIMIT + 1);
        List<Row> rows = jdbc.query("""
                select * from (
                    select m.id, m.occurred_at, br.name as branch, i.name as item, i.schedule, b.batch_no,
                           m.movement_type, coalesce(s.doc_no, p.doc_no) as doc_no, m.qty_change,
                           sum(m.qty_change) over (partition by m.branch_id, i.id order by m.occurred_at, m.id) as balance
                      from inventory_movement m
                      join batch b on b.id = m.batch_id and b.tenant_id = m.tenant_id
                      join item i on i.id = b.item_id and i.tenant_id = m.tenant_id
                      join branch br on br.id = m.branch_id and br.tenant_id = m.tenant_id
                      left join sales_invoice s on s.id = m.source_id and s.tenant_id = m.tenant_id
                      left join purchase_invoice p on p.id = m.source_id and p.tenant_id = m.tenant_id
                     where m.tenant_id = ? and i.schedule in (%s)) x
                 where occurred_at >= ? and occurred_at < ?
                 order by item, branch, occurred_at, id limit ?""".formatted(marks), (rs, n) -> {
            BigDecimal change = rs.getBigDecimal("qty_change");
            return new Row(rs.getTimestamp("occurred_at").toInstant().atZone(ZONE).toLocalDate(),
                    rs.getString("branch"), rs.getString("item"), rs.getString("schedule"), rs.getString("batch_no"),
                    rs.getString("movement_type"), rs.getString("doc_no"),
                    change.signum() > 0 ? change : null, change.signum() < 0 ? change.negate() : null,
                    rs.getBigDecimal("balance"));
        }, args.toArray());
        boolean truncated = rows.size() > LIMIT;
        return new Register(schedules, start, end, truncated, truncated ? rows.subList(0, LIMIT) : rows);
    }

    @Transactional
    public byte[] export(LocalDate from, LocalDate to, String schedule) {
        Register r = register(from, to, schedule);
        if (r.truncated()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_REGISTER_EXPORT_TOO_LARGE",
                    "Choose a shorter date range.");
        }
        StringBuilder csv = new StringBuilder("Date,Branch,Medicine,Schedule,Batch,Movement,Document,In,Out,Balance\r\n");
        for (Row row : r.items()) {
            csv.append(String.join(",", row.date().toString(), cell(row.branch()), cell(row.item()),
                    cell(row.schedule()), cell(row.batchNo()), cell(row.type()), cell(row.docNo()),
                    number(row.inward()), number(row.outward()), number(row.balance()))).append("\r\n");
        }
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.SCHEDULE_X_COPY, TenantContext.requireTenantId(),
                "Downloaded the controlled stock register"));
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String number(BigDecimal v) {
        return v == null ? "" : v.stripTrailingZeros().toPlainString();
    }

    private static String cell(String v) {
        String s = v == null ? "" : v;
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        return '"' + s.replace("\"", "\"\"") + '"';
    }
}
