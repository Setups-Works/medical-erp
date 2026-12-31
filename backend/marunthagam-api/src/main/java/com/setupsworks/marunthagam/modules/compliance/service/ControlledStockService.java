package com.setupsworks.marunthagam.modules.compliance.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.dto.response.ControlledStockResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.ControlledStockRowResponse;
import com.setupsworks.marunthagam.modules.compliance.mapper.ControlledStockMapper;
import com.setupsworks.marunthagam.modules.compliance.repository.ControlledStockRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMP-10: every movement in and out of restricted medicines with the running balance per branch, read from the stock
 * ledger. Which schedules are restricted is configuration. The controller checks the permission.
 */
@Service
public class ControlledStockService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final int LIMIT = 2000;

    private final ControlledStockRepository movements;
    private final ControlledStockMapper mapper;
    private final AuditRecorder audit;
    private final List<String> schedules;

    ControlledStockService(ControlledStockRepository movements, ControlledStockMapper mapper, AuditRecorder audit,
            @Value("${meno.compliance.controlled.schedules:H1,X}") List<String> schedules) {
        this.movements = movements;
        this.mapper = mapper;
        this.audit = audit;
        this.schedules = schedules;
    }

    /** The balance is worked out over all history, then the dates are cut, so the first row carries the opening stock. */
    @Transactional(readOnly = true)
    public ControlledStockResponse register(LocalDate from, LocalDate to, String schedule) {
        LocalDate end = to == null ? LocalDate.now(ZONE) : to;
        LocalDate start = from == null ? end.minusDays(30) : from;
        if (start.isAfter(end)) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_DATE_RANGE_INVALID",
                    "The start date is after the end date.").setProperty("field", "from");
        }
        List<String> wanted = schedule == null || schedule.isBlank() ? schedules : List.of(schedule.strip());
        if (!schedules.containsAll(wanted)) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_REGISTER_SCHEDULE_INVALID",
                    "Choose a restricted schedule.").setProperty("field", "schedule");
        }
        List<ControlledStockRowResponse> rows = movements.movements(TenantContext.requireTenantId(), wanted,
                start.atStartOfDay(ZONE).toInstant(), end.plusDays(1).atStartOfDay(ZONE).toInstant(), ZONE.getId(),
                LIMIT + 1).stream().map(mapper::toRow).toList();
        boolean truncated = rows.size() > LIMIT;
        return new ControlledStockResponse(schedules, start, end, truncated, truncated ? rows.subList(0, LIMIT) : rows);
    }

    @Transactional
    public byte[] export(LocalDate from, LocalDate to, String schedule) {
        ControlledStockResponse r = register(from, to, schedule);
        if (r.truncated()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_REGISTER_EXPORT_TOO_LARGE",
                    "Choose a shorter date range.");
        }
        StringBuilder csv = new StringBuilder("Date,Branch,Medicine,Schedule,Batch,Movement,Document,In,Out,Balance\r\n");
        for (ControlledStockRowResponse row : r.items()) {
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
