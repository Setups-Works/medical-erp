package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.dto.response.AgingBucketResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.AgingPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.AgingRowResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.AgingMapper;
import com.setupsworks.marunthagam.modules.inventory.mapper.DecimalText;
import com.setupsworks.marunthagam.modules.inventory.repository.AgingQueries.Cell;
import com.setupsworks.marunthagam.modules.inventory.repository.AgingQueries.ItemTotal;
import com.setupsworks.marunthagam.modules.inventory.repository.AgingQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock aging (INV-16): what is on hand, grouped by how long it has been here (INWARD: days since the batch was received) or by how
 * long it has left (EXPIRY: days to expiry, with an Expired bucket first). AgingBucketResponse edges are configuration. Value = quantity x
 * landed cost (no cost counts 0); recalled batches and empty balances are left out. Rows are per medicine, largest value first, with
 * the quantity and value in each bucket; the summary totals each bucket over the filter. Limited to the branches the person works at.
 * Needs inventory.aging.view. Builder's rules, confidence C.
 */
@Service
public class AgingService {

    private static final String VIEW = "inventory.aging.view";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final AgingQueries store;
    private final AgingProperties properties;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final ReportExporter exporter;
    private final Clock clock;
    private final AgingMapper mapper;

    AgingService(AgingQueries store, AgingProperties properties, BranchDirectory branches, BranchAccess branchAccess, ReportExporter exporter, Clock clock, AgingMapper mapper) {
        this.mapper = mapper;
        this.store = store;
        this.properties = properties;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.exporter = exporter;
        this.clock = clock;
    }

    private record Scope(UUID tenantId, LocalDate today, List<UUID> branches, String like, boolean expiry, String bucketSql, List<String> labels) {
    }

    private Scope scope(UUID branchId, String q, String basis) {
        UUID tenantId = TenantContext.requireTenantId();
        String b = basis == null || basis.isBlank() ? "INWARD" : basis.trim().toUpperCase(Locale.ROOT);
        if (!b.equals("INWARD") && !b.equals("EXPIRY")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_AGING_BASIS_INVALID", "Age by INWARD date or by EXPIRY.");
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
        boolean expiry = b.equals("EXPIRY");
        List<Integer> edges = expiry ? properties.expiryBucketsDays() : properties.inwardBucketsDays();
        // The CASE is built from configured integers only; the age is in whole days against today in the business zone.
        String age = expiry ? "(b.expiry_date - cast(:today as date))" : "(cast(:today as date) - cast(b.created_at at time zone 'Asia/Kolkata' as date))";
        StringBuilder sql = new StringBuilder("case");
        List<String> labels = new ArrayList<>();
        int idx = 0;
        if (expiry) {
            sql.append(" when ").append(age).append(" < 0 then 0");
            labels.add("Expired");
            idx = 1;
        }
        int prev = -1;
        for (int e : edges) {
            sql.append(" when ").append(age).append(" <= ").append(e).append(" then ").append(idx++);
            labels.add(expiry ? (prev < 0 ? "Within " + e + " days" : (prev + 1) + " to " + e + " days") : (prev < 0 ? "0 to " + e + " days" : (prev + 1) + " to " + e + " days"));
            prev = e;
        }
        sql.append(" else ").append(idx).append(" end");
        labels.add((expiry ? "Beyond " : "Over ") + prev + " days");
        return new Scope(tenantId, LocalDate.ofInstant(clock.instant(), BUSINESS_ZONE), branchId != null ? List.of(branchId) : List.copyOf(mine), like, expiry, sql.toString(), labels);
    }

    @Transactional(readOnly = true)
    public AgingPageResponse list(UUID branchId, String q, String basis, int page, int size) {
        Scope s = scope(branchId, q, basis);
        long total = store.countItems(s.tenantId(), s.today(), s.branches(), s.like(), s.bucketSql());
        long offset = (long) page * size;
        List<ItemTotal> items = offset >= total ? List.of() : store.items(s.tenantId(), s.today(), s.branches(), s.like(), s.bucketSql(), (int) offset, size);
        Map<UUID, List<Cell>> byItem = store.cells(s.tenantId(), s.today(), s.branches(), s.like(), s.bucketSql(), items.stream().map(ItemTotal::itemId).toList()).stream()
                .collect(Collectors.groupingBy(Cell::itemId));
        List<AgingRowResponse> rows = items.stream().map(i -> mapper.toRow(i,
                byItem.getOrDefault(i.itemId(), List.of()).stream().sorted(Comparator.comparingInt(Cell::bucket)).map(mapper::toCell).toList())).toList();
        Map<Integer, AgingQueries.BucketTotal> totals = store.buckets(s.tenantId(), s.today(), s.branches(), s.like(), s.bucketSql()).stream().collect(Collectors.toMap(AgingQueries.BucketTotal::bucket, t -> t));
        List<AgingBucketResponse> buckets = new ArrayList<>();
        for (int i = 0; i < s.labels().size(); i++) {
            AgingQueries.BucketTotal t = totals.getOrDefault(i, new AgingQueries.BucketTotal(i, BigDecimal.ZERO, BigDecimal.ZERO, 0));
            buckets.add(mapper.toBucket(t, s.labels().get(i)));
        }
        return new AgingPageResponse(rows, buckets, s.expiry() ? "EXPIRY" : "INWARD", s.today(), page, size, total, (int) ((total + size - 1) / size));
    }

    /** Every medicine as a CSV row with a value column per bucket (same permission, row cap and audit entry as the other inventory downloads). */
    public long export(UUID branchId, String q, String basis, Sink sink) {
        Scope s = scope(branchId, q, basis);
        List<String> header = new ArrayList<>(List.of("Medicine code", "Medicine", "Quantity", "Value"));
        s.labels().forEach(l -> header.add(l + " (value)"));
        Map<String, Object> shown = new LinkedHashMap<>();
        shown.put("basis", s.expiry() ? "EXPIRY" : "INWARD");
        shown.put("asOn", s.today());
        return exporter.export(new Export(VIEW, "stock-aging", "the stock aging report", header, () -> store.countItems(s.tenantId(), s.today(), s.branches(), s.like(), s.bucketSql()),
                (offset, limit) -> {
                    List<ItemTotal> items = store.items(s.tenantId(), s.today(), s.branches(), s.like(), s.bucketSql(), offset, limit);
                    Map<UUID, Map<Integer, Cell>> cells = new LinkedHashMap<>();
                    store.cells(s.tenantId(), s.today(), s.branches(), s.like(), s.bucketSql(), items.stream().map(ItemTotal::itemId).toList())
                            .forEach(c -> cells.computeIfAbsent(c.itemId(), k -> new LinkedHashMap<>()).put(c.bucket(), c));
                    List<List<String>> out = new ArrayList<>();
                    for (ItemTotal i : items) {
                        List<String> row = new ArrayList<>(List.of(i.itemCode() == null ? "" : i.itemCode(), i.itemName(), DecimalText.plain(i.qty()), DecimalText.two(i.value())));
                        for (int b = 0; b < s.labels().size(); b++) {
                            Cell c = cells.getOrDefault(i.itemId(), Map.of()).get(b);
                            row.add(c == null ? "0.00" : DecimalText.two(c.value()));
                        }
                        out.add(row);
                    }
                    return out;
                }, shown), sink);
    }
}
