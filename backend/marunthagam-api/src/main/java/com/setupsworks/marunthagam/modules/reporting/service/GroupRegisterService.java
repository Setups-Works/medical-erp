package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.sales.api.SalesGroupRegister;
import com.setupsworks.marunthagam.modules.sales.api.SalesGroupRegister.Grouping;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The group register (RPT-22). Needs {@code reporting.groups.view} / {@code .export}. */
@Service
public class GroupRegisterService {

    public static final String VIEW = "reporting.groups.view";
    public static final String EXPORT = "reporting.groups.export";

    private final SalesGroupRegister register;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;

    GroupRegisterService(SalesGroupRegister register, ReportExporter exporter, PermissionChecker permissions) {
        this.register = register;
        this.exporter = exporter;
        this.permissions = permissions;
    }

    /** {@code margin} is null without a known cost; {@code growthPct} is null when the earlier period had no sales. */
    @Schema(name = "GroupRegisterRow")
    public record GroupRegisterRow(String key, String name, String qty, String amount, String margin,
            String previousAmount, String growthPct) {
    }

    @Schema(name = "GroupRegisterPage")
    public record GroupRegisterPage(List<GroupRegisterRow> items, int page, int size, long totalItems,
            int totalPages) {
    }

    @Transactional(readOnly = true)
    public GroupRegisterPage rows(Grouping by, UUID branchId, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = require(VIEW);
        SalesReportService.filter(branchId, from, to, null); // the shared date-range rule
        long total = register.count(tenantId, by, branchId, from, to);
        long offset = (long) page * size;
        List<GroupRegisterRow> rows = offset >= total ? List.of()
                : page(tenantId, by, branchId, from, to, (int) offset, size);
        return new GroupRegisterPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    public long export(Grouping by, UUID branchId, LocalDate from, LocalDate to, Sink sink) {
        UUID tenantId = require(EXPORT);
        SalesReportService.filter(branchId, from, to, null);
        String name = by.name().toLowerCase(Locale.ROOT);
        return exporter.export(new Export(EXPORT, "sales-by-" + name, "the group register by " + name,
                List.of("Name", "Net quantity", "Net sales", "Margin", "Previous period", "Growth %"),
                () -> register.count(tenantId, by, branchId, from, to),
                (offset, limit) -> page(tenantId, by, branchId, from, to, offset, limit).stream().map(r -> {
                    List<String> cells = new ArrayList<>();
                    for (String v : new String[] { r.name(), r.qty(), r.amount(), r.margin(), r.previousAmount(),
                            r.growthPct() }) {
                        cells.add(v == null ? "" : v);
                    }
                    return (List<String>) cells;
                }).toList(),
                Map.of("from", from.toString(), "to", to.toString())), sink);
    }

    private List<GroupRegisterRow> page(UUID tenantId, Grouping by, UUID branchId, LocalDate from, LocalDate to,
            int offset, int limit) {
        return register.rows(tenantId, by, branchId, from, to, offset, limit).stream().map(r -> {
            String margin = r.costedAmount().signum() == 0 ? null : money(r.costedAmount().subtract(r.cost()));
            String growth = r.previousAmount().signum() <= 0 ? null
                    : r.amount().subtract(r.previousAmount()).multiply(BigDecimal.valueOf(100))
                            .divide(r.previousAmount(), 2, RoundingMode.HALF_UP).toPlainString();
            return new GroupRegisterRow(r.key(), r.name(), r.qty().toPlainString(), money(r.amount()), margin,
                    money(r.previousAmount()), growth);
        }).toList();
    }

    private static String money(BigDecimal v) {
        return v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private UUID require(String permission) {
        permissions.require(permission);
        return TenantContext.requireTenantId();
    }
}
