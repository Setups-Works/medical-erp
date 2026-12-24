package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseRates;
import com.setupsworks.marunthagam.modules.sales.api.SalesProfit;
import com.setupsworks.marunthagam.modules.sales.api.SalesProfit.Filter;
import com.setupsworks.marunthagam.modules.sales.api.SalesProfit.Grouping;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gross margin on landed cost by bill, medicine or category, and the buy / sell rate and quantity differences
 * (RPT-06, ANX-01). View needs {@code reporting.profit.view}, download {@code reporting.profit.export}.
 */
@Service
public class ProfitReportService {

    public static final String VIEW = "reporting.profit.view";
    public static final String EXPORT = "reporting.profit.export";

    private final SalesProfit sales;
    private final PurchaseRates purchases;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;

    ProfitReportService(SalesProfit sales, PurchaseRates purchases, ReportExporter exporter,
            PermissionChecker permissions) {
        this.sales = sales;
        this.purchases = purchases;
        this.exporter = exporter;
        this.permissions = permissions;
    }

    /** {@code margin} and {@code marginPct} are null when no line of the row has a known cost. */
    @Schema(name = "ProfitRow")
    public record ProfitRow(String key, String label, LocalDate date, String qty, String taxable, String cost,
            String margin, String marginPct, long uncostedLines) {
    }

    @Schema(name = "ProfitPage")
    public record ProfitPage(List<ProfitRow> items, int page, int size, long totalItems, int totalPages) {
    }

    /**
     * One medicine sold in the period: average buy and sell rate before GST, their difference (sell - buy), the last
     * buy rate less the first (drift), and quantity bought less quantity sold. Buy figures are null when it was not
     * bought in the period.
     */
    @Schema(name = "RateDifferenceRow")
    public record RateRow(UUID itemId, String itemName, String soldQty, String sellRate, String boughtQty,
            String buyRate, String rateDifference, String buyRateDrift, String qtyDifference) {
    }

    @Schema(name = "RateDifferencePage")
    public record RatePage(List<RateRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public ProfitPage profit(Grouping by, UUID branchId, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = require(VIEW);
        Filter f = filter(branchId, from, to);
        long total = sales.count(tenantId, by, f);
        long offset = (long) page * size;
        List<ProfitRow> rows = offset >= total ? List.of() : rows(tenantId, by, f, (int) offset, size);
        return new ProfitPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public RatePage rates(UUID branchId, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = require(VIEW);
        Filter f = filter(branchId, from, to);
        long total = sales.count(tenantId, Grouping.ITEM, f);
        long offset = (long) page * size;
        List<RateRow> rows = offset >= total ? List.of() : rateRows(tenantId, f, (int) offset, size);
        return new RatePage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    public long exportProfit(Grouping by, UUID branchId, LocalDate from, LocalDate to, Sink sink) {
        UUID tenantId = require(EXPORT);
        Filter f = filter(branchId, from, to);
        String name = by.name().toLowerCase(Locale.ROOT);
        return exporter.export(new Export(EXPORT, "profit-by-" + name, "the profit report by " + name,
                List.of("Name", "Date", "Quantity", "Sales before GST", "Cost", "Margin", "Margin %",
                        "Lines without cost"),
                () -> sales.count(tenantId, by, f),
                (offset, limit) -> rows(tenantId, by, f, offset, limit).stream()
                        .map(r -> cells(r.label(), r.date() == null ? null : r.date().toString(), r.qty(),
                                r.taxable(), r.cost(), r.margin(), r.marginPct(),
                                String.valueOf(r.uncostedLines())))
                        .toList(),
                used(f)), sink);
    }

    public long exportRates(UUID branchId, LocalDate from, LocalDate to, Sink sink) {
        UUID tenantId = require(EXPORT);
        Filter f = filter(branchId, from, to);
        return exporter.export(new Export(EXPORT, "rate-difference", "the rate and quantity difference analysis",
                List.of("Medicine", "Sold", "Sell rate", "Bought", "Buy rate", "Rate difference", "Buy rate change",
                        "Quantity difference"),
                () -> sales.count(tenantId, Grouping.ITEM, f),
                (offset, limit) -> rateRows(tenantId, f, offset, limit).stream()
                        .map(r -> cells(r.itemName(), r.soldQty(), r.sellRate(), r.boughtQty(), r.buyRate(),
                                r.rateDifference(), r.buyRateDrift(), r.qtyDifference()))
                        .toList(),
                used(f)), sink);
    }

    private List<ProfitRow> rows(UUID tenantId, Grouping by, Filter f, int offset, int limit) {
        return sales.rows(tenantId, by, f, offset, limit).stream().map(r -> {
            boolean known = r.costedTaxable().signum() != 0 || r.cost().signum() != 0;
            BigDecimal margin = r.costedTaxable().subtract(r.cost());
            String pct = !known || r.costedTaxable().signum() == 0 ? null
                    : margin.multiply(BigDecimal.valueOf(100)).divide(r.costedTaxable(), 2, RoundingMode.HALF_UP)
                            .toPlainString();
            return new ProfitRow(r.key(), r.label(), r.date(), r.qty().toPlainString(), money(r.taxable()),
                    money(r.cost()), known ? money(margin) : null, pct, r.uncostedLines());
        }).toList();
    }

    private List<RateRow> rateRows(UUID tenantId, Filter f, int offset, int limit) {
        var sold = sales.rows(tenantId, Grouping.ITEM, f, offset, limit);
        var bought = purchases.bought(tenantId, f.branchId(), f.from(), f.to(),
                sold.stream().map(r -> UUID.fromString(r.key())).toList());
        return sold.stream().map(r -> {
            UUID id = UUID.fromString(r.key());
            var b = bought.get(id);
            BigDecimal sell = rate(r.taxable(), r.qty());
            BigDecimal buy = b == null ? null : rate(b.taxable(), b.qty());
            return new RateRow(id, r.label(), r.qty().toPlainString(), text(sell),
                    b == null ? null : b.qty().toPlainString(), text(buy),
                    sell == null || buy == null ? null : money(sell.subtract(buy)),
                    b == null ? null : money(b.lastRate().subtract(b.firstRate())),
                    b == null ? null : b.qty().subtract(r.qty()).toPlainString());
        }).toList();
    }

    /** Value per unit; null for a zero quantity. */
    private static BigDecimal rate(BigDecimal value, BigDecimal qty) {
        return qty.signum() == 0 ? null : value.divide(qty, 4, RoundingMode.HALF_UP);
    }

    private static String text(BigDecimal v) {
        return v == null ? null : money(v);
    }

    private static String money(BigDecimal v) {
        return v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private UUID require(String permission) {
        permissions.require(permission);
        return TenantContext.requireTenantId();
    }

    private static Filter filter(UUID branchId, LocalDate from, LocalDate to) {
        SalesReportService.filter(branchId, from, to, null); // the shared date-range rule
        return new Filter(branchId, from, to);
    }

    private static Map<String, Object> used(Filter f) {
        Map<String, Object> used = new LinkedHashMap<>();
        if (f.branchId() != null) {
            used.put("branchId", f.branchId().toString());
        }
        if (f.from() != null) {
            used.put("from", f.from().toString());
        }
        if (f.to() != null) {
            used.put("to", f.to().toString());
        }
        return used;
    }

    private static List<String> cells(String... values) {
        List<String> row = new ArrayList<>(values.length);
        for (String v : values) {
            row.add(v == null ? "" : v);
        }
        return row;
    }
}
