package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.LongSupplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptTotals;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseFinanceTotals;
import com.setupsworks.marunthagam.modules.returns.api.CreditNoteRegister;
import com.setupsworks.marunthagam.modules.sales.api.SalesFinanceTotals;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.Filter;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.Grouping;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sales, POS and sales-return registers and the monthly trends (RPT-02, ANX-06, ANX-07). View needs
 * {@code reporting.salesregister.view}, download {@code reporting.salesregister.export}. Reads only through other modules' APIs.
 */
@Service
public class SalesRegisterReportService {

    /** Longest trend window: a year and the same month of the year before. */
    static final int MAX_TREND_MONTHS = 13;
    public static final String VIEW = "reporting.salesregister.view";
    public static final String EXPORT = "reporting.salesregister.export";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final SalesRegister sales;
    private final CreditNoteRegister returns;
    private final SalesFinanceTotals salesTotals;
    private final PurchaseFinanceTotals purchaseTotals;
    private final CustomerReceiptTotals receipts;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;

    SalesRegisterReportService(SalesRegister sales, CreditNoteRegister returns, SalesFinanceTotals salesTotals,
            PurchaseFinanceTotals purchaseTotals, CustomerReceiptTotals receipts, ReportExporter exporter,
            PermissionChecker permissions) {
        this.sales = sales;
        this.returns = returns;
        this.salesTotals = salesTotals;
        this.purchaseTotals = purchaseTotals;
        this.receipts = receipts;
        this.exporter = exporter;
        this.permissions = permissions;
    }

    @Schema(name = "SalesRegisterGroupRow")
    public record GroupRow(String key, String label, long bills, String taxable, String tax, String total) {
    }

    @Schema(name = "SalesRegisterGroupPage")
    public record GroupPage(List<GroupRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "SalesRegisterBillRow")
    public record BillRow(UUID invoiceId, String docNo, LocalDate docDate, String branchName, String customerName,
            String doctorName, String userName, String paymentMode, String taxable, String tax, String total) {
    }

    @Schema(name = "SalesRegisterBillPage")
    public record BillPage(List<BillRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "SalesRegisterShiftRow")
    public record ShiftRow(UUID shiftId, String branchName, String cashierName, Instant openedAt, Instant closedAt,
            long bills, String total) {
    }

    @Schema(name = "SalesRegisterShiftPage")
    public record ShiftPage(List<ShiftRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "SalesReturnRegisterRow")
    public record ReturnRow(UUID id, String noteNo, LocalDate noteDate, String branchName, String customerName,
            String taxable, String tax, String total) {
    }

    @Schema(name = "SalesReturnRegisterPage")
    public record ReturnPage(List<ReturnRow> items, int page, int size, long totalItems, int totalPages) {
    }

    /** One month: what was billed, what was collected (at the bill plus receipts) and what was bought. */
    @Schema(name = "SalesTrendRow")
    public record TrendRow(String month, String sales, String collected, String purchases) {
    }

    @Schema(name = "SalesTrend")
    public record Trend(List<TrendRow> months) {
    }

    @Transactional(readOnly = true)
    public GroupPage groups(Grouping by, UUID branchId, LocalDate from, LocalDate to, String q, int page, int size) {
        UUID tenantId = viewer();
        Filter f = filter(branchId, from, to, q);
        long total = sales.groupCount(tenantId, by, f);
        long offset = (long) page * size;
        List<GroupRow> rows = offset >= total ? List.of()
                : sales.groups(tenantId, by, f, (int) offset, size).stream().map(r -> new GroupRow(r.key(), r.label(),
                        r.invoices(), money(r.taxable()), money(r.tax()), money(r.total()))).toList();
        return new GroupPage(rows, page, size, total, pages(total, size));
    }

    @Transactional(readOnly = true)
    public BillPage bills(UUID branchId, LocalDate from, LocalDate to, String q, int page, int size) {
        UUID tenantId = viewer();
        Filter f = filter(branchId, from, to, q);
        long total = sales.billCount(tenantId, f);
        long offset = (long) page * size;
        List<BillRow> rows = offset >= total ? List.of() : billRows(tenantId, f, (int) offset, size);
        return new BillPage(rows, page, size, total, pages(total, size));
    }

    @Transactional(readOnly = true)
    public ShiftPage shifts(UUID branchId, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = viewer();
        Filter f = filter(branchId, from, to, null);
        long total = sales.shiftCount(tenantId, f);
        long offset = (long) page * size;
        List<ShiftRow> rows = offset >= total ? List.of() : shiftRows(tenantId, f, (int) offset, size);
        return new ShiftPage(rows, page, size, total, pages(total, size));
    }

    @Transactional(readOnly = true)
    public ReturnPage returns(UUID branchId, LocalDate from, LocalDate to, String q, int page, int size) {
        UUID tenantId = viewer();
        CreditNoteRegister.Filter f = returnFilter(filter(branchId, from, to, q));
        long total = returns.count(tenantId, f);
        long offset = (long) page * size;
        List<ReturnRow> rows = offset >= total ? List.of() : returnRows(tenantId, f, (int) offset, size);
        return new ReturnPage(rows, page, size, total, pages(total, size));
    }

    /** Oldest month first, ending with the current month in India. */
    @Transactional(readOnly = true)
    public Trend trend(int months) {
        UUID tenantId = viewer();
        if (months < 1 || months > MAX_TREND_MONTHS) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_TREND_MONTHS_INVALID",
                    "Choose between 1 and " + MAX_TREND_MONTHS + " months.");
        }
        YearMonth now = YearMonth.now(INDIA);
        List<TrendRow> rows = new ArrayList<>();
        for (int back = months - 1; back >= 0; back--) {
            YearMonth m = now.minusMonths(back);
            LocalDate from = m.atDay(1);
            LocalDate to = m.atEndOfMonth();
            BigDecimal collected = salesTotals.dayFigures(tenantId, from, to).paidAtBill()
                    .add(receipts.received(tenantId, from, to));
            rows.add(new TrendRow(m.toString(), money(salesTotals.totals(tenantId, from, to).total()),
                    money(collected), money(purchaseTotals.totals(tenantId, from, to).total())));
        }
        return new Trend(rows);
    }

    public long exportGroups(Grouping by, UUID branchId, LocalDate from, LocalDate to, String q, Sink sink) {
        UUID tenantId = exporterTenant();
        Filter f = filter(branchId, from, to, q);
        String name = by.name().toLowerCase(Locale.ROOT);
        return export("sales-by-" + name, "the sales register by " + name,
                List.of("Group", "Bills", "Taxable", "Tax", "Total"), () -> sales.groupCount(tenantId, by, f),
                (offset, limit) -> sales.groups(tenantId, by, f, offset, limit).stream()
                        .map(r -> cells(r.label(), String.valueOf(r.invoices()), money(r.taxable()), money(r.tax()),
                                money(r.total())))
                        .toList(),
                f, sink);
    }

    public long exportBills(UUID branchId, LocalDate from, LocalDate to, String q, Sink sink) {
        UUID tenantId = exporterTenant();
        Filter f = filter(branchId, from, to, q);
        return export("sales-bills", "the bill-wise sales register",
                List.of("Bill no", "Date", "Branch", "Customer", "Doctor", "User", "Payment mode", "Taxable", "Tax",
                        "Total"),
                () -> sales.billCount(tenantId, f),
                (offset, limit) -> billRows(tenantId, f, offset, limit).stream()
                        .map(r -> cells(r.docNo(), r.docDate().toString(), r.branchName(), r.customerName(),
                                r.doctorName(), r.userName(), r.paymentMode(), r.taxable(), r.tax(), r.total()))
                        .toList(),
                f, sink);
    }

    public long exportShifts(UUID branchId, LocalDate from, LocalDate to, Sink sink) {
        UUID tenantId = exporterTenant();
        Filter f = filter(branchId, from, to, null);
        return export("sales-shifts", "the POS shift register",
                List.of("Branch", "Cashier", "Opened", "Closed", "Bills", "Sales"),
                () -> sales.shiftCount(tenantId, f),
                (offset, limit) -> shiftRows(tenantId, f, offset, limit).stream()
                        .map(r -> cells(r.branchName(), r.cashierName(), r.openedAt().toString(),
                                r.closedAt() == null ? null : r.closedAt().toString(), String.valueOf(r.bills()),
                                r.total()))
                        .toList(),
                f, sink);
    }

    public long exportReturns(UUID branchId, LocalDate from, LocalDate to, String q, Sink sink) {
        UUID tenantId = exporterTenant();
        Filter f = filter(branchId, from, to, q);
        CreditNoteRegister.Filter rf = returnFilter(f);
        return export("sales-returns", "the sales-return register",
                List.of("Credit note no", "Date", "Branch", "Customer", "Taxable", "Tax", "Total"),
                () -> returns.count(tenantId, rf),
                (offset, limit) -> returnRows(tenantId, rf, offset, limit).stream()
                        .map(r -> cells(r.noteNo(), r.noteDate().toString(), r.branchName(), r.customerName(),
                                r.taxable(), r.tax(), r.total()))
                        .toList(),
                f, sink);
    }

    private UUID viewer() {
        permissions.require(VIEW);
        return TenantContext.requireTenantId();
    }

    private UUID exporterTenant() {
        permissions.require(EXPORT);
        return TenantContext.requireTenantId();
    }

    private long export(String file, String label, List<String> header, LongSupplier count,
            BiFunction<Integer, Integer, List<List<String>>> rows, Filter f, Sink sink) {
        Map<String, Object> used = new LinkedHashMap<>();
        put(used, "branchId", f.branchId());
        put(used, "from", f.from());
        put(used, "to", f.to());
        put(used, "q", f.q());
        return exporter.export(new Export(EXPORT, file, label, header,
                count::getAsLong, rows::apply, used), sink);
    }

    private static void put(Map<String, Object> into, String key, Object value) {
        if (value != null) {
            into.put(key, value.toString());
        }
    }

    private static List<String> cells(String... values) {
        List<String> row = new ArrayList<>(values.length);
        for (String v : values) {
            row.add(v == null ? "" : v);
        }
        return row;
    }

    private List<BillRow> billRows(UUID tenantId, Filter f, int offset, int limit) {
        return sales.bills(tenantId, f, offset, limit).stream()
                .map(r -> new BillRow(r.invoiceId(), r.docNo(), r.docDate(), r.branchName(), r.customerName(),
                        r.doctorName(), r.userName(), r.paymentMode(), money(r.taxable()), money(r.tax()),
                        money(r.total())))
                .toList();
    }

    private List<ShiftRow> shiftRows(UUID tenantId, Filter f, int offset, int limit) {
        return sales.shifts(tenantId, f, offset, limit).stream()
                .map(r -> new ShiftRow(r.shiftId(), r.branchName(), r.cashierName(), r.openedAt(), r.closedAt(),
                        r.bills(), money(r.total())))
                .toList();
    }

    private List<ReturnRow> returnRows(UUID tenantId, CreditNoteRegister.Filter f, int offset, int limit) {
        return returns.notes(tenantId, f, offset, limit).stream()
                .map(r -> new ReturnRow(r.id(), r.noteNo(), r.noteDate(), r.branchName(), r.customerName(),
                        money(r.taxable()), money(r.tax()), money(r.total())))
                .toList();
    }

    private static CreditNoteRegister.Filter returnFilter(Filter f) {
        return new CreditNoteRegister.Filter(f.branchId(), f.from(), f.to(), f.q());
    }

    /** Same range and search rules as the item-wise report. */
    private static Filter filter(UUID branchId, LocalDate from, LocalDate to, String q) {
        return new Filter(branchId, from, to, SalesReportService.filter(branchId, from, to, q).q());
    }

    private static int pages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }

    private static String money(BigDecimal v) {
        return SalesReportService.money(v.setScale(4, RoundingMode.HALF_UP));
    }
}
