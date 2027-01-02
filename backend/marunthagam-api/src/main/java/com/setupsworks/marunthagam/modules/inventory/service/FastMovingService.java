package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.dto.response.FastMovingClassTotalResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.FastMovingPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.FastMovingRowResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.DecimalText;
import com.setupsworks.marunthagam.modules.inventory.mapper.FastMovingMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.FastMovingQueries.Filter;
import com.setupsworks.marunthagam.modules.inventory.repository.FastMovingQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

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

    private static final String VIEW = "inventory.fastmoving.view";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final FastMovingQueries store;
    private final FastMovingProperties properties;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final ReportExporter exporter;
    private final Clock clock;
    private final FastMovingMapper mapper;

    FastMovingService(FastMovingQueries store, FastMovingProperties properties, BranchDirectory branches, BranchAccess branchAccess, ReportExporter exporter, Clock clock, FastMovingMapper mapper) {
        this.mapper = mapper;
        this.store = store;
        this.properties = properties;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.exporter = exporter;
        this.clock = clock;
    }

    private record Scope(UUID tenantId, Filter filter, Instant from, Instant to, LocalDate fromDay, LocalDate toDay, boolean byVolume) {
    }

    private Scope scope(UUID branchId, String q, String abc, String by, LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.requireTenantId();
        String cls = abc == null || abc.isBlank() ? null : abc.trim().toUpperCase(Locale.ROOT);
        if (cls != null && !List.of("A", "B", "C").contains(cls)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_ABC_CLASS_INVALID", "Class must be A, B or C.");
        }
        String measure = by == null || by.isBlank() ? "VALUE" : by.trim().toUpperCase(Locale.ROOT);
        if (!measure.equals("VALUE") && !measure.equals("VOLUME")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_ABC_BASIS_INVALID", "Rank by VALUE or VOLUME.");
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), BUSINESS_ZONE);
        LocalDate end = to == null ? today : to;
        LocalDate start = from == null ? end.minusDays(properties.windowDays() - 1L) : from;
        if (end.isAfter(today) || start.isAfter(end) || ChronoUnit.DAYS.between(start, end) + 1 > properties.maxDays()) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_ABC_PERIOD_INVALID",
                    "Pick a period that ends today or earlier, starts before it ends and is at most " + properties.maxDays() + " days long.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        String like = search.isEmpty() ? null : SearchText.contains(search);
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        Set<UUID> mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
        if (branchId != null && !mine.contains(branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        return new Scope(tenantId, new Filter(branchId != null ? List.of(branchId) : mine, like, cls), start.atStartOfDay(BUSINESS_ZONE).toInstant(),
                end.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant(), start, end, measure.equals("VOLUME"));
    }

    @Transactional(readOnly = true)
    public FastMovingPageResponse list(UUID branchId, String q, String abc, String by, LocalDate from, LocalDate to, int page, int size) {
        Scope s = scope(branchId, q, abc, by, from, to);
        int a = properties.aPercent();
        int b = properties.bPercent();
        long total = store.count(s.tenantId(), s.from(), s.to(), s.byVolume(), a, b, s.filter());
        long offset = (long) page * size;
        List<FastMovingRowResponse> rows = offset >= total ? List.of() : store.page(s.tenantId(), s.from(), s.to(), s.byVolume(), a, b, s.filter(), (int) offset, size).stream().map(mapper::toRow).toList();
        Map<String, FastMovingClassTotalResponse> byClass = new LinkedHashMap<>();
        for (String c : List.of("A", "B", "C")) {
            byClass.put(c, new FastMovingClassTotalResponse(c, 0, "0"));
        }
        for (var t : store.classTotals(s.tenantId(), s.from(), s.to(), s.byVolume(), a, b, s.filter())) {
            byClass.put(t.abc(), mapper.toClassTotal(t, s.byVolume() ? DecimalText.plain(t.value()) : DecimalText.two(t.value())));
        }
        var f = store.flow(s.tenantId(), s.from(), s.to(), s.filter());
        return new FastMovingPageResponse(rows, new ArrayList<>(byClass.values()), mapper.toFlow(f), s.fromDay(), s.toDay(),
                s.byVolume() ? "VOLUME" : "VALUE", a, b, page, size, total, (int) ((total + size - 1) / size));
    }

    /** Every row of the filter as a CSV file (same permission, row cap and audit entry as the other inventory downloads). */
    public long export(UUID branchId, String q, String abc, String by, LocalDate from, LocalDate to, Sink sink) {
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
                    FastMovingRowResponse l = mapper.toRow(r);
                    return new ArrayList<>(Arrays.asList(String.valueOf(l.rank()), l.itemCode() == null ? "" : l.itemCode(), l.itemName(), l.abc(), l.soldQty(), l.soldValue(), l.share(),
                            l.cumulativeShare(), l.opening(), l.in(), l.out(), l.closing()));
                }).toList(), shown), sink);
    }
}
