package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryWindow;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ExpiryActionResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ExpiryBatchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ExpiryPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ExpirySummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ExpirySupplierLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ExpirySupplierPageResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.ExpiryMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.ExpiryQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.ExpiryQueries.Range;
import com.setupsworks.marunthagam.modules.inventory.repository.ExpiryQueries.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.security.TenantContext;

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
public class ExpiryService {

    private final ExpiryQueries store;
    private final StockQueries stockStore;
    private final InventoryLimitsProperties limits;
    private final Clock clock;
    private final ExpiryMapper mapper;

    ExpiryService(ExpiryQueries store, StockQueries stockStore, InventoryLimitsProperties limits, Clock clock, ExpiryMapper mapper) {
        this.mapper = mapper;
        this.store = store;
        this.stockStore = stockStore;
        this.limits = limits;
        this.clock = clock;
    }

    /**
     * Near-expiry and expired stock grouped by supplier (RPT-05, for returns). Same window semantics as {@link #get};
     * the attribution rule is {@link ExpiryQueries#PURCHASE_INVOICE_SOURCE}'s (builder's choice, Prakalya to confirm).
     */
    @Transactional(readOnly = true)
    public ExpirySupplierPageResponse suppliers(String windowText, UUID branchId, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        ExpiryWindow window = window(windowText);
        checkBranch(tenantId, branchId);
        Range range = range(window);
        long total = store.supplierCount(tenantId, range, branchId);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<ExpirySupplierLineResponse> rows = offset >= total ? List.of()
                : store.suppliers(tenantId, range, branchId, (int) offset, size).stream()
                        .map(mapper::toSupplier).toList();
        return new ExpirySupplierPageResponse(rows, page, size, total, (int) ((total + size - 1) / size), window.key(),
                limits.expiryWindowsDays());
    }

    /** The window the client asked for, checked against the configured ones (400 when it is not one of them). */
    ExpiryWindow window(String windowText) {
        List<Integer> windows = limits.expiryWindowsDays();
        return ExpiryWindow.parse(windowText, windows).orElseThrow(() -> new MarunthagamException(
                ErrorKind.INVALID, "INVENTORY_EXPIRY_WINDOW_INVALID",
                "Choose EXPIRED or one of the windows: " + windows + " days."));
    }

    Range range(ExpiryWindow window) {
        LocalDate today = StockRules.today(clock);
        return new Range(window.expired(), today, window.expired() ? today : window.lastDay(today));
    }

    void checkBranch(UUID tenantId, UUID branchId) {
        if (branchId != null && !stockStore.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
    }

    @Transactional(readOnly = true)
    public ExpiryPageResponse get(String windowText, UUID branchId, String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        List<Integer> windows = limits.expiryWindowsDays();
        ExpiryWindow window = window(windowText);
        String search = StockService.search(q);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        Range range = range(window);
        long total = store.count(tenantId, range, branchId, search);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<ExpiryBatchResponse> rows = offset >= total ? List.of()
                : store.page(tenantId, range, branchId, search, (int) offset, size).stream()
                        .map(r -> batch(r, today)).toList();
        ExpiryQueries.Summary s = store.summary(tenantId, branchId, search, today, windows);
        List<ExpirySummaryResponse> summary = new ArrayList<>();
        for (int i = 0; i < windows.size(); i++) {
            summary.add(mapper.toSummary(ExpiryWindow.ofDays(windows.get(i)).key(), s.windows().get(i)));
        }
        summary.add(mapper.toSummary(ExpiryWindow.EXPIRED_KEY, s.expired()));
        return new ExpiryPageResponse(window.key(), windows, rows, page, size, total, (int) ((total + size - 1) / size),
                summary, actions());
    }

    ExpiryBatchResponse batch(Row r, LocalDate today) {
        return mapper.toBatch(r, StockRules.daysToExpiry(r.expiryDate(), today),
                StockRules.batchValue(r.qty(), StockRules.unitCost(r.landedCost(), r.purchaseRate())));
    }

    /** The actions of INV-05. Each is done on its own page, which checks its own permission. */
    static List<ExpiryActionResponse> actions() {
        return List.of(
                new ExpiryActionResponse("RETURN_TO_SUPPLIER", true, "Make a purchase return for the batches the supplier takes back."),
                new ExpiryActionResponse("DISCOUNT", true, "Set up an offer so the batch sells before it expires."),
                new ExpiryActionResponse("TRANSFER", true, "Send stock to a branch that sells it faster."));
    }
}
