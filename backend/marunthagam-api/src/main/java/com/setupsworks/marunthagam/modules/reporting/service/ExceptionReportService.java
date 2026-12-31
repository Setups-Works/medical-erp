package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.sales.api.SalesExceptions;
import com.setupsworks.marunthagam.modules.sales.api.SalesExceptions.Filter;
import com.setupsworks.marunthagam.modules.sales.api.SalesExceptions.Kind;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The exception (bill audit) report (RPT-18). Needs {@code reporting.exceptions.view} / {@code .export}. */
@Service
public class ExceptionReportService {

    public static final String VIEW = "reporting.exceptions.view";
    public static final String EXPORT = "reporting.exceptions.export";

    private final SalesExceptions exceptions;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;

    ExceptionReportService(SalesExceptions exceptions, ReportExporter exporter, PermissionChecker permissions) {
        this.exceptions = exceptions;
        this.exporter = exporter;
        this.permissions = permissions;
    }

    @Schema(name = "ExceptionRow")
    public record ExceptionRow(Kind kind, Instant at, String userName, String branchName, String docNo, String detail,
            String amount) {
    }

    @Schema(name = "ExceptionPage")
    public record ExceptionPage(List<ExceptionRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "ExceptionDayRow")
    public record DayRow(LocalDate day, String userName, Kind kind, long count) {
    }

    @Schema(name = "ExceptionDayPage")
    public record DayPage(List<DayRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public ExceptionPage list(Kind kind, UUID branchId, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = require(VIEW);
        Filter f = filter(kind, branchId, from, to);
        long total = exceptions.count(tenantId, f);
        long offset = (long) page * size;
        List<ExceptionRow> rows = offset >= total ? List.of() : rows(tenantId, f, (int) offset, size);
        return new ExceptionPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public DayPage byUserAndDay(Kind kind, UUID branchId, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = require(VIEW);
        Filter f = filter(kind, branchId, from, to);
        long total = exceptions.byUserAndDayCount(tenantId, f);
        long offset = (long) page * size;
        List<DayRow> rows = offset >= total ? List.of()
                : exceptions.byUserAndDay(tenantId, f, (int) offset, size).stream()
                        .map(r -> new DayRow(r.day(), r.userName(), r.kind(), r.count())).toList();
        return new DayPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    public long export(Kind kind, UUID branchId, LocalDate from, LocalDate to, Sink sink) {
        UUID tenantId = require(EXPORT);
        Filter f = filter(kind, branchId, from, to);
        Map<String, Object> used = new LinkedHashMap<>();
        if (kind != null) {
            used.put("kind", kind.name());
        }
        if (from != null) {
            used.put("from", from.toString());
        }
        if (to != null) {
            used.put("to", to.toString());
        }
        return exporter.export(new Export(EXPORT, "exceptions", "the exception report",
                List.of("Exception", "When", "User", "Branch", "Document", "Detail", "Amount"),
                () -> exceptions.count(tenantId, f),
                (offset, limit) -> rows(tenantId, f, offset, limit).stream().map(r -> {
                    List<String> cells = new ArrayList<>();
                    for (String v : new String[] { r.kind().name(), r.at().toString(), r.userName(), r.branchName(),
                            r.docNo(), r.detail(), r.amount() }) {
                        cells.add(v == null ? "" : v);
                    }
                    return cells;
                }).map(c -> (List<String>) c).toList(),
                used), sink);
    }

    private List<ExceptionRow> rows(UUID tenantId, Filter f, int offset, int limit) {
        return exceptions.rows(tenantId, f, offset, limit).stream()
                .map(r -> new ExceptionRow(r.kind(), r.at(), r.userName(), r.branchName(), r.docNo(), r.detail(),
                        r.amount() == null ? null : r.amount().setScale(4, RoundingMode.HALF_UP).toPlainString()))
                .toList();
    }

    private UUID require(String permission) {
        permissions.require(permission);
        return TenantContext.requireTenantId();
    }

    private static Filter filter(Kind kind, UUID branchId, LocalDate from, LocalDate to) {
        SalesReportService.filter(branchId, from, to, null); // the shared date-range rule
        return new Filter(kind, branchId, from, to);
    }
}
