package com.setupsworks.marunthagam.modules.reporting.service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.reporting.service.BranchDashboardService.BranchRow;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.stereotype.Service;

/** CSV download of the branch comparison (RPT-10), the same rows as the screen. */
@Service
public class BranchReportExportService {

    public static final String EXPORT = "reporting.branch.export";

    private final BranchDashboardService dashboard;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;

    BranchReportExportService(BranchDashboardService dashboard, ReportExporter exporter,
            PermissionChecker permissions) {
        this.dashboard = dashboard;
        this.exporter = exporter;
        this.permissions = permissions;
    }

    public long branches(LocalDate from, LocalDate to, Sink sink) {
        permissions.require(EXPORT);
        var data = dashboard.get(from, to);
        List<List<String>> rows = data.branches().stream().map(BranchReportExportService::cells).toList();
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("from", data.from().toString());
        filters.put("to", data.to().toString());
        return exporter.export(new Export(EXPORT, "branch-comparison", "the branch comparison",
                List.of("Branch", "Bills", "Sales", "Share of sales %", "Margin", "Margin %", "Bills without cost",
                        "Stock value", "Near-expiry batches", "Near-expiry value", "Expired batches", "Expired value"),
                () -> rows.size(),
                (offset, limit) -> rows.subList(Math.min(offset, rows.size()), Math.min(offset + limit, rows.size())),
                filters), sink);
    }

    private static List<String> cells(BranchRow r) {
        return List.of(r.name(), String.valueOf(r.bills()), r.sales(), r.salesSharePct(),
                r.margin() == null ? "" : r.margin(), r.marginPct() == null ? "" : r.marginPct(),
                String.valueOf(r.uncostedBills()), r.stockValue(), String.valueOf(r.nearExpiryBatches()),
                r.nearExpiryValue(), String.valueOf(r.expiredBatches()), r.expiredValue());
    }
}
