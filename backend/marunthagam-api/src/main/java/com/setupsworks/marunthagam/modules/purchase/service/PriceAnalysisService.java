package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.purchase.repository.PriceAnalysisStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PriceAnalysisService {

    public static final String VIEW = "purchase.supplierprice.view";
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final PriceAnalysisStore store;
    private final PermissionChecker permissions;

    PriceAnalysisService(PriceAnalysisStore store, PermissionChecker permissions) {
        this.store = store;
        this.permissions = permissions;
    }

    @Schema(name = "PurchasePriceItemSummary")
    public record PriceItemSummary(UUID itemId, String itemCode, String itemName, String lowestRate,
            String highestRate, String latestRate, UUID latestSupplierId, String latestSupplierName,
            LocalDate latestDate, long supplierCount, long purchaseCount, String previousRate,
            String changePct) {}

    @Schema(name = "PurchasePriceItemPage")
    public record ItemPage(List<PriceItemSummary> items, int page, int size, long totalItems, int totalPages) {}

    public record HistoryRow(UUID supplierId, String supplierName, UUID invoiceId, String docNo,
            String supplierInvoiceNo, LocalDate invoiceDate, String rate, String qty,
            String previousRate, String changePct) {}

    @Schema(name = "PurchasePriceDetail")
    public record Detail(UUID itemId, String itemCode, String itemName, String lowestRate,
            String highestRate, String latestRate, long supplierCount, long purchaseCount,
            List<HistoryRow> items, int page, int size, long totalItems, int totalPages) {}

    public record Filters(UUID supplierId, UUID branchId, LocalDate from, LocalDate to, String q) {}

    @Transactional(readOnly = true)
    public ItemPage items(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        checkRange(f.from(), f.to());
        String search = normalize(f.q());
        long total = store.countItems(tenantId, f.supplierId(), f.branchId(), f.from(), f.to(), search);
        long offset = (long) page * size;
        List<PriceItemSummary> rows = offset >= total ? List.of()
                : store.items(tenantId, f.supplierId(), f.branchId(), f.from(), f.to(), search,
                        (int) offset, size).stream().map(PriceAnalysisService::item).toList();
        return new ItemPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Detail detail(UUID itemId, Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        checkRange(f.from(), f.to());
        if (!store.itemExists(tenantId, itemId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PURCHASE_PRICE_ITEM_NOT_FOUND",
                    "This medicine doesn't exist.");
        }
        long total = store.countHistory(tenantId, itemId, f.supplierId(), f.branchId(), f.from(), f.to());
        long offset = (long) page * size;
        List<HistoryRow> rows = offset >= total ? List.of()
                : store.history(tenantId, itemId, f.supplierId(), f.branchId(), f.from(), f.to(),
                        (int) offset, size).stream().map(PriceAnalysisService::history).toList();
        BigDecimal lowest = null;
        BigDecimal highest = null;
        BigDecimal latest = null;
        long supplierCount = 0;
        for (var row : rows) {
            BigDecimal rate = new BigDecimal(row.rate());
            lowest = lowest == null || rate.compareTo(lowest) < 0 ? rate : lowest;
            highest = highest == null || rate.compareTo(highest) > 0 ? rate : highest;
            latest = latest == null ? rate : latest;
        }
        // The item summary is the cheapest reliable source for exact totals; history uses the first page only.
        // Read aggregate values through a second store call without changing the page shape.
        ItemPage summary = items(new Filters(f.supplierId(), f.branchId(), f.from(), f.to(), null), 0, 200);
        PriceItemSummary found = summary.items().stream().filter(r -> r.itemId().equals(itemId)).findFirst().orElse(null);
        if (found != null) {
            lowest = found.lowestRate() == null ? lowest : new BigDecimal(found.lowestRate());
            highest = found.highestRate() == null ? highest : new BigDecimal(found.highestRate());
            latest = found.latestRate() == null ? latest : new BigDecimal(found.latestRate());
            supplierCount = found.supplierCount();
        }
        return new Detail(itemId, found == null ? null : found.itemCode(), found == null ? null : found.itemName(),
                money(lowest), money(highest), money(latest), supplierCount, total,
                rows, page, size, total, (int) ((total + size - 1) / size));
    }

    private static PriceItemSummary item(PriceAnalysisStore.ItemRow r) {
        BigDecimal change = change(r);
        return new PriceItemSummary(r.itemId(), r.itemCode(), r.itemName(), money(r.lowestRate()),
                money(r.highestRate()), money(r.latestRate()), r.latestSupplierId(), r.latestSupplierName(),
                r.latestDate(), r.supplierCount(), r.purchaseCount(), money(r.previousRate()),
                change == null ? null : change.toPlainString());
    }

    private static HistoryRow history(PriceAnalysisStore.HistoryRow r) {
        BigDecimal change = change(r);
        return new HistoryRow(r.supplierId(), r.supplierName(), r.invoiceId(), r.docNo(),
                r.supplierInvoiceNo(), r.invoiceDate(), money(r.rate()), money(r.qty()),
                money(r.previousRate()), change == null ? null : change.toPlainString());
    }

    private static BigDecimal change(PriceAnalysisStore.ItemRow r) {
        return r.previousRate() == null || r.previousRate().signum() == 0
                ? null : r.latestRate().subtract(r.previousRate()).divide(r.previousRate(), 4, RoundingMode.HALF_UP)
                .multiply(HUNDRED).setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal change(PriceAnalysisStore.HistoryRow r) {
        return r.previousRate() == null || r.previousRate().signum() == 0
                ? null : r.rate().subtract(r.previousRate()).divide(r.previousRate(), 4, RoundingMode.HALF_UP)
                .multiply(HUNDRED).setScale(4, RoundingMode.HALF_UP);
    }

    private static String money(BigDecimal v) {
        return v == null ? null : v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private static String normalize(String q) {
        if (q == null) return null;
        String s = q.trim();
        return s.isBlank() ? null : s;
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_PRICE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
    }
}
