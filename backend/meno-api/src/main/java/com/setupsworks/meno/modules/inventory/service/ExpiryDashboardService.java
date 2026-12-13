package com.setupsworks.meno.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.inventory.domain.ExpiryWindow;
import com.setupsworks.meno.modules.inventory.domain.StockRules;
import com.setupsworks.meno.modules.inventory.repository.ExpiryStore;
import com.setupsworks.meno.modules.inventory.repository.ExpiryStore.Figures;
import com.setupsworks.meno.modules.inventory.repository.ExpiryStore.Range;
import com.setupsworks.meno.modules.inventory.repository.ExpiryStore.Row;
import com.setupsworks.meno.modules.inventory.repository.StockStore;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Expiry dashboard (/inventory/expiry, INV-05), read only. Needs {@code inventory.stock.view}; the tenant comes
 * from the token. Lists batches that still have stock by window: "N days" = 0 to N days left (cumulative), EXPIRED =
 * already past expiry. The windows come from {@code meno.inventory.expiry-windows-days}. Days are counted from the
 * Asia/Kolkata calendar day ({@link StockRules#today}). The summary covers the branch and search filters but not the
 * window, so the tabs can show every window's count at once.
 *
 * <p>The actions the feature lists (return to supplier, discount, transfer) depend on modules that are not built, so
 * they are returned as not available with the reason, never faked. Value uses the unconfirmed batch-cost rule of
 * {@link StockRules}.
 */
@Service
public class ExpiryDashboardService {

    static final int MIN_SEARCH = StockService.MIN_SEARCH;

    private final ExpiryStore store;
    private final StockStore stockStore;
    private final InventoryLimitsProperties limits;
    private final PermissionChecker permissions;
    private final Clock clock;

    ExpiryDashboardService(ExpiryStore store, StockStore stockStore, InventoryLimitsProperties limits,
            PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.stockStore = stockStore;
        this.limits = limits;
        this.permissions = permissions;
        this.clock = clock;
    }

    public record ExpiryBatch(UUID batchId, UUID itemId, String itemCode, String itemName, String batchNo,
            UUID branchId, String branchName, LocalDate expiryDate, long daysToExpiry, String qty, String mrp,
            String landedCost, String value, String status) {
    }

    /** One tab: {@code window} is "30", "60", "90" (as configured) or "EXPIRED". */
    public record ExpirySummary(String window, long batchCount, String qty, String value) {
    }

    /** A thing the page would offer; {@code available} is false while the module it needs is not built. */
    public record ExpiryAction(String key, boolean available, String reason) {
    }

    /** API_GUIDELINES.md page envelope plus the configured windows, the tab summary and the actions. */
    public record ExpiryPage(String window, List<Integer> windows, List<ExpiryBatch> items, int page, int size,
            long totalItems, int totalPages, List<ExpirySummary> summary, List<ExpiryAction> actions) {
    }

    /** One supplier of the expiring stock; {@code supplierId} / name are null for stock with no single supplier. */
    public record ExpirySupplierLine(UUID supplierId, String supplierName, String batches, String quantity,
            String value) {
    }

    /** API_GUIDELINES.md page envelope plus the window and the configured windows. */
    public record ExpirySupplierPage(List<ExpirySupplierLine> items, int page, int size, long totalItems,
            int totalPages, String window, List<Integer> windows) {
    }

    /**
     * Near-expiry and expired stock grouped by supplier (RPT-05, for returns). Same window semantics as {@link #get};
     * the attribution rule is {@link ExpiryStore#PURCHASE_INVOICE_SOURCE}'s (builder's choice, Prakalya to confirm).
     */
    @Transactional(readOnly = true)
    public ExpirySupplierPage suppliers(String windowText, UUID branchId, int page, int size) {
        permissions.require(StockService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        ExpiryWindow window = window(windowText);
        checkBranch(tenantId, branchId);
        Range range = range(window);
        long total = store.supplierCount(tenantId, range, branchId);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<ExpirySupplierLine> rows = offset >= total ? List.of()
                : store.suppliers(tenantId, range, branchId, (int) offset, size).stream()
                        .map(ExpiryDashboardService::supplierLine).toList();
        return new ExpirySupplierPage(rows, page, size, total, (int) ((total + size - 1) / size), window.key(),
                limits.expiryWindowsDays());
    }

    static ExpirySupplierLine supplierLine(ExpiryStore.SupplierRow r) {
        return new ExpirySupplierLine(r.supplierId(), r.supplierName(), Long.toString(r.batchCount()),
                StockRules.text(r.qty()), r.value() == null ? null : StockRules.text(r.value()));
    }

    /** The window the client asked for, checked against the configured ones (400 when it is not one of them). */
    ExpiryWindow window(String windowText) {
        List<Integer> windows = limits.expiryWindowsDays();
        return ExpiryWindow.parse(windowText, windows).orElseThrow(() -> new MenoException(
                HttpStatus.BAD_REQUEST, "INVENTORY_EXPIRY_WINDOW_INVALID",
                "Choose EXPIRED or one of the windows: " + windows + " days."));
    }

    Range range(ExpiryWindow window) {
        LocalDate today = StockRules.today(clock);
        return new Range(window.expired(), today, window.expired() ? today : window.lastDay(today));
    }

    void checkBranch(UUID tenantId, UUID branchId) {
        if (branchId != null && !stockStore.branchExists(tenantId, branchId)) {
            throw new MenoException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
    }

    @Transactional(readOnly = true)
    public ExpiryPage get(String windowText, UUID branchId, String q, int page, int size) {
        permissions.require(StockService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<Integer> windows = limits.expiryWindowsDays();
        ExpiryWindow window = window(windowText);
        String search = search(q);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        Range range = range(window);
        long total = store.count(tenantId, range, branchId, search);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<ExpiryBatch> rows = offset >= total ? List.of()
                : store.page(tenantId, range, branchId, search, (int) offset, size).stream()
                        .map(r -> batch(r, today)).toList();
        ExpiryStore.Summary s = store.summary(tenantId, branchId, search, today, windows);
        List<ExpirySummary> summary = new ArrayList<>();
        for (int i = 0; i < windows.size(); i++) {
            summary.add(summary(ExpiryWindow.ofDays(windows.get(i)).key(), s.windows().get(i)));
        }
        summary.add(summary(ExpiryWindow.EXPIRED_KEY, s.expired()));
        return new ExpiryPage(window.key(), windows, rows, page, size, total, (int) ((total + size - 1) / size),
                summary, actions());
    }

    private static ExpirySummary summary(String window, Figures f) {
        return new ExpirySummary(window, f.batchCount(), StockRules.text(f.qty()), StockRules.text(f.value()));
    }

    static ExpiryBatch batch(Row r, LocalDate today) {
        BigDecimal value = StockRules.batchValue(r.qty(), StockRules.unitCost(r.landedCost(), r.purchaseRate()));
        return new ExpiryBatch(r.batchId(), r.itemId(), r.itemCode(), r.itemName(), r.batchNo(), r.branchId(),
                r.branchName(), r.expiryDate(), StockRules.daysToExpiry(r.expiryDate(), today),
                StockRules.text(r.qty()), StockRules.text(r.mrp()),
                r.landedCost() == null ? null : StockRules.text(r.landedCost()),
                value == null ? null : StockRules.text(value), r.status());
    }

    /** The actions of INV-05, honestly not available: each needs a module that does not exist yet. */
    static List<ExpiryAction> actions() {
        return List.of(
                new ExpiryAction("RETURN_TO_SUPPLIER", false,
                        "Needs purchase returns (RET-03), which are not built yet."),
                new ExpiryAction("DISCOUNT", false,
                        "Needs pricing and schemes (the pricing module), which are not built yet."),
                new ExpiryAction("TRANSFER", false,
                        "Needs stock transfers between branches (INV-06), which are not built yet."));
    }

    static String search(String q) {
        String search = q == null ? null : q.trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            return null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "INVENTORY_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        return search;
    }
}
