package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
import com.setupsworks.marunthagam.modules.inventory.dto.response.NonMovingClassTotalResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.NonMovingPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.NonMovingRowResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.NonMovingMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.NonMovingQueries.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.NonMovingQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dead / slow-moving stock (INV-13): what is on the shelf and not selling, with what it cost. DEAD: no sale for {@code deadDays}
 * (never sold counts) and the stock was already held that long, so new stock is never called dead. SLOW: sold, but at the rate of
 * the last {@code slowWindowDays} the stock would last longer than {@code slowCoverDays}; stock held a full window with no sales
 * at all is slow too. Stock value is quantity x landed cost (a batch without a cost counts 0). Rows are limited to the branches
 * the person works at; worst value first. Needs inventory.nonmoving.view. The thresholds can be overridden per request within
 * limits; the CSV download needs the same permission. Builder's rules, confidence C.
 */
@Service
public class NonMovingService {

    private static final String VIEW = "inventory.nonmoving.view";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    static final List<String> CLASSES = List.of("DEAD", "SLOW");

    private final NonMovingQueries store;
    private final NonMovingProperties properties;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final ReportExporter exporter;
    private final Clock clock;
    private final NonMovingMapper mapper;

    NonMovingService(NonMovingQueries store, NonMovingProperties properties, BranchDirectory branches, BranchAccess branchAccess, ReportExporter exporter, Clock clock, NonMovingMapper mapper) {
        this.mapper = mapper;
        this.store = store;
        this.properties = properties;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.exporter = exporter;
        this.clock = clock;
    }

    private record Scope(UUID tenantId, NonMovingQueries.Filter filter, Instant deadFrom, Instant windowFrom, int deadDays, int windowDays, int coverDays, Instant now) {
    }

    private Scope scope(UUID branchId, String q, String classification, Integer deadDays, Integer coverDays) {
        UUID tenantId = TenantContext.requireTenantId();
        String cls = classification == null || classification.isBlank() ? null : classification.trim().toUpperCase(Locale.ROOT);
        if (cls != null && !CLASSES.contains(cls)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_NONMOVING_CLASS_INVALID", "Class must be DEAD or SLOW.");
        }
        int dead = deadDays == null ? properties.deadDays() : deadDays;
        int cover = coverDays == null ? properties.slowCoverDays() : coverDays;
        if (dead < 30 || dead > 1095 || cover < 30 || cover > 3650) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_NONMOVING_THRESHOLD_INVALID", "Days without a sale: 30 to 1095. Days of cover: 30 to 3650.");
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
        Instant now = clock.instant();
        return new Scope(tenantId, new NonMovingQueries.Filter(branchId != null ? List.of(branchId) : mine, like, cls), now.minus(dead, ChronoUnit.DAYS),
                now.minus(properties.slowWindowDays(), ChronoUnit.DAYS), dead, properties.slowWindowDays(), cover, now);
    }

    @Transactional(readOnly = true)
    public NonMovingPageResponse list(UUID branchId, String q, String classification, Integer deadDays, Integer coverDays, int page, int size) {
        Scope s = scope(branchId, q, classification, deadDays, coverDays);
        long total = store.count(s.tenantId(), s.deadFrom(), s.windowFrom(), s.windowDays(), s.coverDays(), s.filter());
        long offset = (long) page * size;
        List<NonMovingRowResponse> rows = offset >= total ? List.of() : store.page(s.tenantId(), s.deadFrom(), s.windowFrom(), s.windowDays(), s.coverDays(), s.filter(), (int) offset, size).stream()
                .map(r -> line(r, s)).toList();
        NonMovingClassTotalResponse dead = new NonMovingClassTotalResponse(0, "0.00");
        NonMovingClassTotalResponse slow = new NonMovingClassTotalResponse(0, "0.00");
        for (NonMovingQueries.ClassTotal t : store.totals(s.tenantId(), s.deadFrom(), s.windowFrom(), s.windowDays(), s.coverDays(), s.filter())) {
            NonMovingClassTotalResponse c = mapper.toClassTotal(t);
            if ("DEAD".equals(t.classification())) {
                dead = c;
            } else {
                slow = c;
            }
        }
        return new NonMovingPageResponse(rows, dead, slow, s.deadDays(), s.windowDays(), s.coverDays(), page, size, total, (int) ((total + size - 1) / size));
    }

    /** Every row of the filter as a CSV file (same permission, row cap and audit entry as the other inventory downloads). */
    public long export(UUID branchId, String q, String classification, Integer deadDays, Integer coverDays, Sink sink) {
        Scope s = scope(branchId, q, classification, deadDays, coverDays);
        Map<String, Object> shown = new LinkedHashMap<>();
        shown.put("class", s.filter().classification());
        shown.put("deadDays", s.deadDays());
        shown.put("coverDays", s.coverDays());
        return exporter.export(new Export(VIEW, "non-moving-stock", "the dead and slow-moving stock report",
                List.of("Medicine code", "Medicine", "Branch", "Class", "On hand", "Value", "Nearest expiry", "Days held", "Last sale", "Days since last sale", "Sold in window", "Days of cover"),
                () -> store.count(s.tenantId(), s.deadFrom(), s.windowFrom(), s.windowDays(), s.coverDays(), s.filter()),
                (offset, limit) -> store.page(s.tenantId(), s.deadFrom(), s.windowFrom(), s.windowDays(), s.coverDays(), s.filter(), offset, limit).stream().<List<String>>map(r -> {
                    NonMovingRowResponse l = line(r, s);
                    return new ArrayList<>(Arrays.asList(l.itemCode() == null ? "" : l.itemCode(), l.itemName(), l.branchName(), l.classification(), l.onHand(), l.value(),
                            String.valueOf(l.nearestExpiry()), String.valueOf(l.daysHeld()), l.lastSale() == null ? "" : l.lastSale().toString(),
                            l.daysSinceLastSale() == null ? "" : String.valueOf(l.daysSinceLastSale()), l.soldInWindow(), l.daysOfCover() == null ? "" : l.daysOfCover()));
                }).toList(), shown), sink);
    }

    private NonMovingRowResponse line(Row r, Scope s) {
        LocalDate lastSale = r.lastSale() == null ? null : LocalDate.ofInstant(r.lastSale(), BUSINESS_ZONE);
        LocalDate today = LocalDate.ofInstant(s.now(), BUSINESS_ZONE);
        long held = ChronoUnit.DAYS.between(LocalDate.ofInstant(r.heldSince(), BUSINESS_ZONE), today);
        BigDecimal cover = r.soldInWindow().signum() <= 0 ? null
                : r.onHand().multiply(BigDecimal.valueOf(s.windowDays())).divide(r.soldInWindow(), 0, RoundingMode.HALF_UP);
        return mapper.toRow(r, held, lastSale, lastSale == null ? null : ChronoUnit.DAYS.between(lastSale, today), r.soldInWindow().max(BigDecimal.ZERO), cover);
    }
}
