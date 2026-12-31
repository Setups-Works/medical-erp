package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptStore;
import com.setupsworks.marunthagam.modules.purchase.repository.OrderReceiptStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pending purchase order lines (PUR-19): what is still to come on issued orders, per supplier and medicine. Needs
 * {@code purchase.order.view}; read only. ⚠ Lists every branch of the tenant, like the order list.
 */
@Service
public class PendingOrderLineService {

    static final int MIN_SEARCH = 2;

    private final OrderReceiptStore store;
    private final PermissionChecker permissions;

    PendingOrderLineService(OrderReceiptStore store, PermissionChecker permissions) {
        this.store = store;
        this.permissions = permissions;
    }

    public record PendingOrderLine(UUID orderLineId, UUID orderId, String orderNo, LocalDate orderDate,
            LocalDate expectedDate, UUID supplierId, String supplierName, UUID branchId, String branchName,
            UUID itemId, String itemCode, String itemName, String orderedQty, String receivedQty, String pendingQty,
            String rate) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record PendingOrderLinePage(List<PendingOrderLine> items, int page, int size, long totalItems,
            int totalPages) {
    }

    @Transactional(readOnly = true)
    public PendingOrderLinePage list(UUID supplierId, UUID branchId, String q, List<UUID> orderIds, int page,
            int size) {
        permissions.require(PurchaseOrderService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = q == null || q.isBlank() ? null : q.trim().replaceAll("\\s+", " ");
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        OrderReceiptStore.Filter filter = new OrderReceiptStore.Filter(supplierId, branchId,
                search == null ? null : GoodsReceiptStore.likePattern(search), orderIds);
        long total = store.count(tenantId, filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<PendingOrderLine> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(PendingOrderLineService::view).toList();
        return new PendingOrderLinePage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    private static PendingOrderLine view(OrderReceiptStore.OpenLine l) {
        return new PendingOrderLine(l.orderLineId(), l.orderId(), l.orderNo(), l.orderDate(), l.expectedDate(),
                l.supplierId(), l.supplierName(), l.branchId(), l.branchName(), l.itemId(), l.itemCode(), l.itemName(),
                text(l.orderedQty(), 3), text(l.receivedQty(), 3), text(l.pendingQty(), 3), text(l.rate(), 4));
    }

    private static String text(BigDecimal v, int scale) {
        return v.setScale(scale, RoundingMode.HALF_UP).toPlainString();
    }
}
