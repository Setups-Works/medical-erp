package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.party.api.CreditCustomers;
import com.setupsworks.marunthagam.modules.party.api.PartyAreas;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptLedgerSource;
import com.setupsworks.marunthagam.modules.sales.api.SalesLedgerSource;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * How promptly customers pay (RPT-19), from posted bills and the receipts allocated to them. Days are weighted by the
 * amount paid: a bill's due date is its date plus the customer's credit days. Money left on account and opening
 * balances are not matched to a bill, so they are not counted. Needs {@code reporting.paybehaviour.view|export}.
 */
@Service
public class PaymentBehaviourService {

    public static final String VIEW = "reporting.paybehaviour.view";
    public static final String EXPORT = "reporting.paybehaviour.export";

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    public enum Grouping {
        CUSTOMER, AREA
    }

    private final CreditCustomers customers;
    private final SalesLedgerSource invoices;
    private final CustomerReceiptLedgerSource receipts;
    private final PartyAreas areas;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;
    private final Clock clock;

    PaymentBehaviourService(CreditCustomers customers, SalesLedgerSource invoices,
            CustomerReceiptLedgerSource receipts, PartyAreas areas, ReportExporter exporter,
            PermissionChecker permissions, Clock clock) {
        this.customers = customers;
        this.invoices = invoices;
        this.receipts = receipts;
        this.areas = areas;
        this.exporter = exporter;
        this.permissions = permissions;
        this.clock = clock;
    }

    /**
     * {@code averageDays} is bill date to payment; {@code previousDays} is the same for the period just before;
     * {@code trendDays} is their difference (above 0 = paying slower). {@code averageDelayDays} and
     * {@code billsPaidLate} only cover customers with credit days. A null means "not known".
     */
    @Schema(name = "PaymentBehaviourRow")
    public record BehaviourRow(String key, String name, String area, int customers, String paid, int billsPaid,
            int billsPaidLate, Integer averageDays, Integer averageDelayDays, Integer previousDays, Integer trendDays) {
    }

    @Schema(name = "PaymentBehaviourPage")
    public record BehaviourPage(LocalDate from, LocalDate to, List<BehaviourRow> items, int page, int size,
            long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public BehaviourPage rows(Grouping by, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = require(VIEW);
        LocalDate end = to == null ? LocalDate.now(clock.withZone(BUSINESS_ZONE)) : to;
        LocalDate start = from == null ? end.minusDays(89) : from;
        SalesReportService.filter(null, start, end, null); // the shared date-range rule
        List<BehaviourRow> all = all(tenantId, by, start, end);
        long offset = (long) page * size;
        List<BehaviourRow> items = offset >= all.size() ? List.of()
                : all.subList((int) offset, (int) Math.min(all.size(), offset + size));
        return new BehaviourPage(start, end, items, page, size, all.size(), (all.size() + size - 1) / size);
    }

    public long export(Grouping by, LocalDate from, LocalDate to, Sink sink) {
        UUID tenantId = require(EXPORT);
        LocalDate end = to == null ? LocalDate.now(clock.withZone(BUSINESS_ZONE)) : to;
        LocalDate start = from == null ? end.minusDays(89) : from;
        SalesReportService.filter(null, start, end, null);
        List<BehaviourRow> all = all(tenantId, by, start, end);
        return exporter.export(new Export(EXPORT, "payment-behaviour", "the payment behaviour report",
                List.of("Name", "Area", "Customers", "Paid", "Bills paid", "Paid late", "Average days",
                        "Average delay", "Previous days", "Change"),
                () -> all.size(),
                (offset, limit) -> all.stream().skip(offset).limit(limit).map(r -> {
                    List<String> cells = new ArrayList<>();
                    for (Object v : new Object[] { r.name(), r.area(), r.customers(), r.paid(), r.billsPaid(),
                            r.billsPaidLate(), r.averageDays(), r.averageDelayDays(), r.previousDays(),
                            r.trendDays() }) {
                        cells.add(v == null ? "" : v.toString());
                    }
                    return (List<String>) cells;
                }).toList(),
                Map.of("by", by.name(), "from", start.toString(), "to", end.toString())), sink);
    }

    /** Running totals of one customer or area. */
    private static final class Tally {
        private String name;
        private String area;
        private int customers;
        private BigDecimal paid = BigDecimal.ZERO;
        private BigDecimal dayAmount = BigDecimal.ZERO;
        private BigDecimal dueAmount = BigDecimal.ZERO;
        private BigDecimal delayAmount = BigDecimal.ZERO;
        private BigDecimal previousPaid = BigDecimal.ZERO;
        private BigDecimal previousDayAmount = BigDecimal.ZERO;
        private int billsPaid;
        private int billsLate;

        private void add(Tally o) {
            customers += o.customers;
            paid = paid.add(o.paid);
            dayAmount = dayAmount.add(o.dayAmount);
            dueAmount = dueAmount.add(o.dueAmount);
            delayAmount = delayAmount.add(o.delayAmount);
            previousPaid = previousPaid.add(o.previousPaid);
            previousDayAmount = previousDayAmount.add(o.previousDayAmount);
            billsPaid += o.billsPaid;
            billsLate += o.billsLate;
        }

        private BehaviourRow row(String key) {
            Integer days = average(dayAmount, paid);
            Integer before = average(previousDayAmount, previousPaid);
            return new BehaviourRow(key, name, area, customers, paid.setScale(4, RoundingMode.HALF_UP).toPlainString(),
                    billsPaid, billsLate, days, average(delayAmount, dueAmount), before,
                    days == null || before == null ? null : days - before);
        }

        private static Integer average(BigDecimal weighted, BigDecimal amount) {
            return amount.signum() == 0 ? null : weighted.divide(amount, 0, RoundingMode.HALF_UP).intValue();
        }
    }

    /** Slowest payers first. Only customers who paid something against a bill in the period. */
    private List<BehaviourRow> all(UUID tenantId, Grouping by, LocalDate from, LocalDate to) {
        LocalDate previousFrom = from.minusDays(ChronoUnit.DAYS.between(from, to) + 1);
        var list = customers.search(tenantId, null);
        List<UUID> ids = list.stream().map(CreditCustomers.Customer::id).toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        var bills = invoices.postedInvoicesOf(tenantId, ids);
        Map<UUID, List<CustomerReceiptLedgerSource.LedgerReceipt>> paid = new HashMap<>();
        receipts.countedReceipts(tenantId, ids)
                .forEach(r -> paid.computeIfAbsent(r.customerId(), k -> new ArrayList<>()).add(r));
        Map<UUID, String> cities = areas.cities(tenantId);

        Map<String, Tally> rows = new TreeMap<>();
        for (var c : list) {
            Map<UUID, LocalDate> billDates = new HashMap<>();
            bills.getOrDefault(c.id(), List.of()).forEach(b -> billDates.put(b.id(), b.docDate()));
            Tally t = new Tally();
            t.customers = 1;
            Map<UUID, Boolean> billsPaid = new HashMap<>();
            for (var receipt : paid.getOrDefault(c.id(), List.of())) {
                LocalDate on = receipt.receiptDate();
                if (on.isBefore(previousFrom) || on.isAfter(to)) {
                    continue;
                }
                for (var allocation : receipt.allocations().entrySet()) {
                    LocalDate billed = billDates.get(allocation.getKey());
                    if (billed == null) {
                        continue;
                    }
                    BigDecimal amount = allocation.getValue();
                    BigDecimal weighted = amount.multiply(BigDecimal.valueOf(Math.max(0, ChronoUnit.DAYS.between(billed, on))));
                    if (on.isBefore(from)) {
                        t.previousPaid = t.previousPaid.add(amount);
                        t.previousDayAmount = t.previousDayAmount.add(weighted);
                        continue;
                    }
                    t.paid = t.paid.add(amount);
                    t.dayAmount = t.dayAmount.add(weighted);
                    boolean late = false;
                    if (c.creditDays() != null) {
                        long delay = Math.max(0, ChronoUnit.DAYS.between(billed.plusDays(c.creditDays()), on));
                        t.dueAmount = t.dueAmount.add(amount);
                        t.delayAmount = t.delayAmount.add(amount.multiply(BigDecimal.valueOf(delay)));
                        late = delay > 0;
                    }
                    billsPaid.merge(allocation.getKey(), late, Boolean::logicalOr);
                }
            }
            if (t.paid.signum() == 0) {
                continue;
            }
            t.billsPaid = billsPaid.size();
            t.billsLate = (int) billsPaid.values().stream().filter(Boolean::booleanValue).count();
            String area = cities.getOrDefault(c.id(), "");
            String key = by == Grouping.AREA ? area : c.id().toString();
            Tally row = rows.computeIfAbsent(key, k -> new Tally());
            row.name = by == Grouping.AREA ? area : c.name();
            row.area = area;
            row.add(t);
        }
        return rows.entrySet().stream().map(e -> e.getValue().row(e.getKey()))
                .sorted(Comparator.comparing(BehaviourRow::averageDays, Comparator.reverseOrder())
                        .thenComparing(BehaviourRow::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private UUID require(String permission) {
        permissions.require(permission);
        return TenantContext.requireTenantId();
    }
}
