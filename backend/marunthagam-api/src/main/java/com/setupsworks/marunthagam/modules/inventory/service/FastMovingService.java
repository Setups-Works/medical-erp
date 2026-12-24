package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.repository.FastMovingStore;
import com.setupsworks.marunthagam.modules.inventory.repository.FastMovingStore.Filter;
import com.setupsworks.marunthagam.modules.inventory.repository.FastMovingStore.Row;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fast-moving stock (ANX-02): the medicines ranked by what was consumed in a period, with ABC classes and the stock-flow card.
 * Consumed = sales less sales returns, in quantity (VOLUME) or at landed cost (VALUE, the default). Medicines with nothing consumed
 * are not ranked (they show on the non-moving page). A medicine is A while the share of the measure before it is under aPercent,
 * B under bPercent, else C. Each row carries the flow of that medicine over the period (opening + in - out = closing, from the
 * ledger); the flow card totals the value of every medicine with movements. Rows are limited to the branches the person works at.
 * Needs inventory.fastmoving.view. Builder's rules, confidence C.
 */
@Service
public class FastMovingService {

    public static final String VIEW = "inventory.fastmoving.view";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    @Schema(name = "FastMovingRow")
    public record Line(int rank, UUID itemId, String itemCode, String itemName, String abc, String soldQty, String soldValue, String share, String cumulativeShare, String opening, String in,
            String out, String closing) {
    }

    @Schema(name = "FastMovingClassTotal")
    public record ClassTotal(String abc, long items, String value) {
    }

    @Schema(name = "FastMovingFlow")
    public record FlowCard(String openingValue, String inValue, String outValue, String closingValue) {
    }

    @Schema(name = "FastMovingPage")
    public record Page(List<Line> items, List<ClassTotal> classes, FlowCard flow, LocalDate from, LocalDate to, String by, int aPercent, int bPercent, int page, int size, long totalItems,
            int totalPages) {
    }

    private final FastMovingStore store;
    private final FastMovingProperties properties;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;
    private final Clock clock;

    FastMovingService(FastMovingStore store, FastMovingProperties properties, BranchDirectory branches, BranchAccess branchAccess, ReportExporter exporter, PermissionChecker permissions,
            Clock clock) {
        this.store = store;
        this.properties = properties;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.exporter = exporter;
        this.permissions = permissions;
        this.clock = clock;
    }

    private record Scope(UUID tenantId, Filter filter, Instant from, Instant to, LocalDate fromDay, LocalDate toDay, boolean byVolume) {
    }

    private Scope scope(UUID branchId, String q, String abc, String by, LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.requireTenantId();
        String cls = abc == null || abc.isBlank() ? null : abc.trim().toUpperCase(Locale.ROOT);
        if (cls != null && !List.of("A", "B", "C").contains(cls)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_ABC_CLASS_INVALID", "Class must be A, B or C.");
        }
        String measure = by == null || by.isBlank() ? "VALUE" : by.trim().toUpperCase(Locale.ROOT);
        if (!measure.equals("VALUE") && !measure.equals("VOLUME")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_ABC_BASIS_INVALID", "Rank by VALUE or VOLUME.");
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), BUSINESS_ZONE);
        LocalDate end = to == null ? today : to;
        LocalDate start = from == null ? end.minusDays(properties.windowDays() - 1L) : from;
        if (end.isAfter(today) || start.isAfter(end) || ChronoUnit.DAYS.between(start, end) + 1 > properties.maxDays()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_ABC_PERIOD_INVALID",
                    "Pick a period that ends today or earlier, starts before it ends and is at most " + properties.maxDays() + " days long.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        String like = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        Set<UUID> mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
        if (branchId != null && !mine.contains(branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        return new Scope(tenantId, new Filter(branchId != null ? List.of(branchId) : mine, like, cls), start.atStartOfDay(BUSINESS_ZONE).toInstant(),
                end.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant(), start, end, measure.equals("VOLUME"));
    }

    @Transactional(readOnly = true)
    public Page list(UUID branchId, String q, String abc, String by, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(VIEW);
        Scope s = scope(branchId, q, abc, by, from, to);
        int a = properties.aPercent();
        int b = properties.bPercent();
        long total = store.count(s.tenantId(), s.from(), s.to(), s.byVolume(), a, b, s.filter());
        long offset = (long) page * size;
        List<Line> rows = offset >= total ? List.of() : store.page(s.tenantId(), s.from(), s.to(), s.byVolume(), a, b, s.filter(), (int) offset, size).stream().map(FastMovingService::line).toList();
        Map<String, ClassTotal> byClass = new LinkedHashMap<>();
        for (String c : List.of("A", "B", "C")) {
            byClass.put(c, new ClassTotal(c, 0, "0"));
        }
        for (var t : store.classTotals(s.tenantId(), s.from(), s.to(), s.byVolume(), a, b, s.filter())) {
            byClass.put(t.abc(), new ClassTotal(t.abc(), t.items(), s.byVolume() ? qty(t.value()) : money(t.value())));
        }
        var f = store.flow(s.tenantId(), s.from(), s.to(), s.filter());
        return new Page(rows, new ArrayList<>(byClass.values()), new FlowCard(money(f.openingValue()), money(f.inValue()), money(f.outValue()), money(f.closingValue())), s.fromDay(), s.toDay(),
                s.byVolume() ? "VOLUME" : "VALUE", a, b, page, size, total, (int) ((total + size - 1) / size));
    }

    /** Every row of the filter as a CSV file (same permission, row cap and audit entry as the other inventory downloads). */
    public long export(UUID branchId, String q, String abc, String by, LocalDate from, LocalDate to, Sink sink) {
        permissions.require(VIEW);
        Scope s = scope(branchId, q, abc, by, from, to);
        int a = properties.aPercent();
        int b = properties.bPercent();
        Map<String, Object> shown = new LinkedHashMap<>();
        shown.put("from", s.fromDay());
        shown.put("to", s.toDay());
        shown.put("by", s.byVolume() ? "VOLUME" : "VALUE");
        shown.put("class", s.filter().abc());
        return exporter.export(new Export(VIEW, "fast-moving-stock", "the ABC ranking and stock flow",
                List.of("Rank", "Medicine code", "Medicine", "Class", "Sold quantity", "Sold value", "Share %", "Cumulative %", "Opening", "In", "Out", "Closing"),
                () -> store.count(s.tenantId(), s.from(), s.to(), s.byVolume(), a, b, s.filter()),
                (offset, limit) -> store.page(s.tenantId(), s.from(), s.to(), s.byVolume(), a, b, s.filter(), offset, limit).stream().<List<String>>map(r -> {
                    Line l = line(r);
                    return new ArrayList<>(java.util.Arrays.asList(String.valueOf(l.rank()), l.itemCode() == null ? "" : l.itemCode(), l.itemName(), l.abc(), l.soldQty(), l.soldValue(), l.share(),
                            l.cumulativeShare(), l.opening(), l.in(), l.out(), l.closing()));
                }).toList(), shown), sink);
    }

    private static Line line(Row r) {
        return new Line(r.rank(), r.itemId(), r.itemCode(), r.itemName(), r.abc(), qty(r.soldQty()), money(r.soldValue()), pct(r.share()), pct(r.cumulativeShare()), qty(r.opening()), qty(r.in()),
                qty(r.out()), qty(r.closing()));
    }

    private static String qty(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String pct(BigDecimal v) {
        return v.setScale(1, RoundingMode.HALF_UP).toPlainString();
    }
}
