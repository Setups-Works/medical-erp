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
import com.setupsworks.marunthagam.modules.inventory.repository.NonMovingStore;
import com.setupsworks.marunthagam.modules.inventory.repository.NonMovingStore.Row;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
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

    public static final String VIEW = "inventory.nonmoving.view";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    static final List<String> CLASSES = List.of("DEAD", "SLOW");

    @Schema(name = "NonMovingRow")
    public record Line(UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, String classification, String onHand, String value, LocalDate nearestExpiry,
            long daysHeld, LocalDate lastSale, Long daysSinceLastSale, String soldInWindow, String daysOfCover) {
    }

    @Schema(name = "NonMovingClassTotal")
    public record ClassTotal(long rows, String value) {
    }

    @Schema(name = "NonMovingPage")
    public record Page(List<Line> items, ClassTotal dead, ClassTotal slow, int deadDays, int slowWindowDays, int slowCoverDays, int page, int size, long totalItems, int totalPages) {
    }

    private final NonMovingStore store;
    private final NonMovingProperties properties;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;
    private final Clock clock;

    NonMovingService(NonMovingStore store, NonMovingProperties properties, BranchDirectory branches, BranchAccess branchAccess, ReportExporter exporter, PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.exporter = exporter;
        this.permissions = permissions;
        this.clock = clock;
    }

    private record Scope(UUID tenantId, NonMovingStore.Filter filter, Instant deadFrom, Instant windowFrom, int deadDays, int windowDays, int coverDays, Instant now) {
    }

    private Scope scope(UUID branchId, String q, String classification, Integer deadDays, Integer coverDays) {
        UUID tenantId = TenantContext.requireTenantId();
        String cls = classification == null || classification.isBlank() ? null : classification.trim().toUpperCase(Locale.ROOT);
        if (cls != null && !CLASSES.contains(cls)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_NONMOVING_CLASS_INVALID", "Class must be DEAD or SLOW.");
        }
        int dead = deadDays == null ? properties.deadDays() : deadDays;
        int cover = coverDays == null ? properties.slowCoverDays() : coverDays;
        if (dead < 30 || dead > 1095 || cover < 30 || cover > 3650) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_NONMOVING_THRESHOLD_INVALID", "Days without a sale: 30 to 1095. Days of cover: 30 to 3650.");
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
        Instant now = clock.instant();
        return new Scope(tenantId, new NonMovingStore.Filter(branchId != null ? List.of(branchId) : mine, like, cls), now.minus(dead, ChronoUnit.DAYS),
                now.minus(properties.slowWindowDays(), ChronoUnit.DAYS), dead, properties.slowWindowDays(), cover, now);
    }

    @Transactional(readOnly = true)
    public Page list(UUID branchId, String q, String classification, Integer deadDays, Integer coverDays, int page, int size) {
        permissions.require(VIEW);
        Scope s = scope(branchId, q, classification, deadDays, coverDays);
        long total = store.count(s.tenantId(), s.deadFrom(), s.windowFrom(), s.windowDays(), s.coverDays(), s.filter());
        long offset = (long) page * size;
        List<Line> rows = offset >= total ? List.of() : store.page(s.tenantId(), s.deadFrom(), s.windowFrom(), s.windowDays(), s.coverDays(), s.filter(), (int) offset, size).stream()
                .map(r -> line(r, s)).toList();
        ClassTotal dead = new ClassTotal(0, "0.00");
        ClassTotal slow = new ClassTotal(0, "0.00");
        for (Object[] t : store.totals(s.tenantId(), s.deadFrom(), s.windowFrom(), s.windowDays(), s.coverDays(), s.filter())) {
            ClassTotal c = new ClassTotal((Long) t[1], money((BigDecimal) t[2]));
            if ("DEAD".equals(t[0])) {
                dead = c;
            } else {
                slow = c;
            }
        }
        return new Page(rows, dead, slow, s.deadDays(), s.windowDays(), s.coverDays(), page, size, total, (int) ((total + size - 1) / size));
    }

    /** Every row of the filter as a CSV file (same permission, row cap and audit entry as the other inventory downloads). */
    public long export(UUID branchId, String q, String classification, Integer deadDays, Integer coverDays, Sink sink) {
        permissions.require(VIEW);
        Scope s = scope(branchId, q, classification, deadDays, coverDays);
        Map<String, Object> shown = new LinkedHashMap<>();
        shown.put("class", s.filter().classification());
        shown.put("deadDays", s.deadDays());
        shown.put("coverDays", s.coverDays());
        return exporter.export(new Export(VIEW, "non-moving-stock", "the dead and slow-moving stock report",
                List.of("Medicine code", "Medicine", "Branch", "Class", "On hand", "Value", "Nearest expiry", "Days held", "Last sale", "Days since last sale", "Sold in window", "Days of cover"),
                () -> store.count(s.tenantId(), s.deadFrom(), s.windowFrom(), s.windowDays(), s.coverDays(), s.filter()),
                (offset, limit) -> store.page(s.tenantId(), s.deadFrom(), s.windowFrom(), s.windowDays(), s.coverDays(), s.filter(), offset, limit).stream().<List<String>>map(r -> {
                    Line l = line(r, s);
                    return new ArrayList<>(java.util.Arrays.asList(l.itemCode() == null ? "" : l.itemCode(), l.itemName(), l.branchName(), l.classification(), l.onHand(), l.value(),
                            String.valueOf(l.nearestExpiry()), String.valueOf(l.daysHeld()), l.lastSale() == null ? "" : l.lastSale().toString(),
                            l.daysSinceLastSale() == null ? "" : String.valueOf(l.daysSinceLastSale()), l.soldInWindow(), l.daysOfCover() == null ? "" : l.daysOfCover()));
                }).toList(), shown), sink);
    }

    private Line line(Row r, Scope s) {
        LocalDate lastSale = r.lastSale() == null ? null : LocalDate.ofInstant(r.lastSale(), BUSINESS_ZONE);
        LocalDate today = LocalDate.ofInstant(s.now(), BUSINESS_ZONE);
        long held = ChronoUnit.DAYS.between(LocalDate.ofInstant(r.heldSince(), BUSINESS_ZONE), today);
        BigDecimal cover = r.soldInWindow().signum() <= 0 ? null
                : r.onHand().multiply(BigDecimal.valueOf(s.windowDays())).divide(r.soldInWindow(), 0, RoundingMode.HALF_UP);
        return new Line(r.branchId(), r.branchName(), r.itemId(), r.itemCode(), r.itemName(), r.classification(), r.onHand().stripTrailingZeros().toPlainString(), money(r.value()),
                r.nearestExpiry(), held, lastSale, lastSale == null ? null : ChronoUnit.DAYS.between(lastSale, today), r.soldInWindow().max(BigDecimal.ZERO).stripTrailingZeros().toPlainString(),
                cover == null ? null : cover.toPlainString());
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
