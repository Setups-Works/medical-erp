package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.inventory.api.BranchStock;
import com.setupsworks.marunthagam.modules.inventory.api.ManufacturerStock;
import com.setupsworks.marunthagam.modules.sales.api.ManufacturerSales;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manufacturer-wise reports (/reports/manufacturers, RPT-20): per manufacturer, the sales and returns of a period (posted bills and posted sales returns, before GST) and the stock on hand today with
 * what is expired and what is near expiry (the business's near-expiry window), valued at landed cost. Medicines with no manufacturer are one row, "No manufacturer". Sales come from
 * {@link ManufacturerSales}, stock from {@link ManufacturerStock}; the two are merged here. Needs reporting.manufacturer.view, download .export (audited).
 */
@Service
public class ManufacturerReportService {

    @ConfigurationProperties("meno.reporting.manufacturers")
    public record Properties(@DefaultValue("90") int defaultDays, @DefaultValue("732") int maxDays, @DefaultValue("25") int pageSize, @DefaultValue("100") int maxPageSize) {
    }

    @Schema(name = "ManufacturerReportRow")
    public record Row(String manufacturerId, String name, long bills, String soldQty, String soldAmount, String returnedQty, String returnedAmount, String returnRatePct, String netAmount, String stockQty, String stockValue,
            String expiredValue, String nearExpiryValue, long batches) {
    }

    @Schema(name = "ManufacturerReportTotals")
    public record Totals(String soldAmount, String returnedAmount, String netAmount, String stockValue, String expiredValue, String nearExpiryValue) {
    }

    @Schema(name = "ManufacturerReport")
    public record Report(LocalDate from, LocalDate to, LocalDate stockOn, int nearExpiryDays, Totals totals, List<Row> items, int page, int size, long totalItems, int totalPages) {
    }

    private static final String VIEW = "reporting.manufacturer.view";
    private static final String EXPORT = "reporting.manufacturer.export";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final ManufacturerSales sales;
    private final ManufacturerStock stock;
    private final BranchStock branchStock;
    private final ReportExporter exporter;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final Clock clock;

    ManufacturerReportService(ManufacturerSales sales, ManufacturerStock stock, BranchStock branchStock, ReportExporter exporter, Properties properties, PermissionChecker permissions, Clock clock) {
        this.sales = sales;
        this.stock = stock;
        this.branchStock = branchStock;
        this.exporter = exporter;
        this.properties = properties;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Report report(UUID branchId, LocalDate from, LocalDate to, String q, Integer page, Integer size) {
        permissions.require(VIEW);
        Built b = build(TenantContext.requireTenantId(), branchId, from, to, q);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        int offset = Math.min(pg * sz, b.rows().size());
        return new Report(b.from(), b.to(), b.today(), b.near(), b.totals(), b.rows().subList(offset, Math.min(offset + sz, b.rows().size())), pg, sz, b.rows().size(), (b.rows().size() + sz - 1) / sz);
    }

    public long export(UUID branchId, LocalDate from, LocalDate to, String q, Sink sink) {
        permissions.require(EXPORT);
        Built b = build(TenantContext.requireTenantId(), branchId, from, to, q);
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("from", b.from().toString());
        filters.put("to", b.to().toString());
        filters.put("branchId", branchId);
        filters.put("q", q == null || q.isBlank() ? null : q.trim());
        return exporter.export(new Export(EXPORT, "manufacturer-wise", "the manufacturer-wise report", List.of("Manufacturer", "Bills", "Sold qty", "Sold", "Returned qty", "Returned", "Return rate %", "Net sales", "Stock qty", "Stock value", "Expired value", "Near-expiry value"),
                () -> b.rows().size(), (offset, limit) -> b.rows().subList(Math.min(offset, b.rows().size()), Math.min(offset + limit, b.rows().size())).stream()
                        .map(r -> List.of(r.name(), String.valueOf(r.bills()), r.soldQty(), r.soldAmount(), r.returnedQty(), r.returnedAmount(), r.returnRatePct() == null ? "" : r.returnRatePct(), r.netAmount(), r.stockQty(), r.stockValue(), r.expiredValue(), r.nearExpiryValue())).toList(),
                filters), sink);
    }

    private record Built(LocalDate from, LocalDate to, LocalDate today, int near, Totals totals, List<Row> rows) {
    }

    private Built build(UUID tenantId, UUID branchId, LocalDate fromDate, LocalDate toDate, String q) {
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        LocalDate to = toDate == null ? today : toDate;
        LocalDate from = fromDate == null ? to.minusDays(properties.defaultDays() - 1L) : fromDate;
        if (from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID", "The From date must be on or before the To date.").setProperty("field", "from");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > properties.maxDays()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_TOO_LARGE", "Choose a period of at most " + properties.maxDays() + " days.").setProperty("field", "from");
        }
        String needle = SalesReportService.search(q);
        int near = branchStock.nearExpiryDays();
        Map<String, ManufacturerSales.Row> sold = new LinkedHashMap<>();
        sales.rows(tenantId, branchId, from, to).forEach(r -> sold.put(r.key(), r));
        Map<String, ManufacturerStock.Row> held = new LinkedHashMap<>();
        stock.rows(tenantId, branchId, today, near).forEach(r -> held.put(r.key(), r));
        java.util.Set<String> keys = new java.util.LinkedHashSet<>(sold.keySet());
        keys.addAll(held.keySet());
        List<Row> rows = new ArrayList<>();
        BigDecimal tSold = BigDecimal.ZERO;
        BigDecimal tRet = BigDecimal.ZERO;
        BigDecimal tStock = BigDecimal.ZERO;
        BigDecimal tExp = BigDecimal.ZERO;
        BigDecimal tNear = BigDecimal.ZERO;
        for (String key : keys) {
            var s = sold.get(key);
            var h = held.get(key);
            String name = (s != null ? s.name() : h.name());
            if (name == null || name.isBlank()) {
                name = "No manufacturer";
            }
            if (needle != null && !name.toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT))) {
                continue;
            }
            BigDecimal soldAmount = s == null ? BigDecimal.ZERO : s.soldAmount();
            BigDecimal retAmount = s == null ? BigDecimal.ZERO : s.returnedAmount();
            BigDecimal rate = soldAmount.signum() == 0 ? null : retAmount.multiply(BigDecimal.valueOf(100)).divide(soldAmount, 2, RoundingMode.HALF_UP);
            rows.add(new Row(key.isEmpty() ? null : key, name, s == null ? 0 : s.bills(), two(s == null ? BigDecimal.ZERO : s.soldQty()), two(soldAmount), two(s == null ? BigDecimal.ZERO : s.returnedQty()), two(retAmount),
                    rate == null ? null : rate.toPlainString(), two(soldAmount.subtract(retAmount)), two(h == null ? BigDecimal.ZERO : h.stockQty()), two(h == null ? BigDecimal.ZERO : h.stockValue()), two(h == null ? BigDecimal.ZERO : h.expiredValue()),
                    two(h == null ? BigDecimal.ZERO : h.nearValue()), h == null ? 0 : h.batches()));
            tSold = tSold.add(soldAmount);
            tRet = tRet.add(retAmount);
            tStock = tStock.add(h == null ? BigDecimal.ZERO : h.stockValue());
            tExp = tExp.add(h == null ? BigDecimal.ZERO : h.expiredValue());
            tNear = tNear.add(h == null ? BigDecimal.ZERO : h.nearValue());
        }
        rows.sort(Comparator.comparing((Row r) -> new BigDecimal(r.netAmount())).reversed().thenComparing(r -> new BigDecimal(r.stockValue()), Comparator.reverseOrder()).thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER));
        return new Built(from, to, today, near, new Totals(two(tSold), two(tRet), two(tSold.subtract(tRet)), two(tStock), two(tExp), two(tNear)), rows);
    }

    private static String two(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
