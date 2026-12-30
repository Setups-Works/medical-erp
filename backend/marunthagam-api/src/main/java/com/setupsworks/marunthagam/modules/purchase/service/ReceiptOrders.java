package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.purchase.domain.OrderAllocation;
import com.setupsworks.marunthagam.modules.purchase.repository.OrderReceiptStore;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * The orders one goods received note is made for (PUR-19): checks them, shares the received quantities out and records
 * it. Runs inside {@code GoodsReceiptService.create}'s transaction, which audits the note with its orders.
 *
 * <p>⚠ Rules set here, Prakalya to confirm: only issued orders, all of the note's supplier and branch, each with
 * something still pending; at least one received medicine must be on them. See {@link OrderAllocation} for the shares.
 */
@Component
class ReceiptOrders {

    private final OrderReceiptStore store;

    ReceiptOrders(OrderReceiptStore store) {
        this.store = store;
    }

    /** What was chosen, with repeats and blanks dropped; 400 over the limit. */
    Set<UUID> chosen(List<UUID> orderIds, int maxOrders) {
        Set<UUID> ids = new LinkedHashSet<>();
        if (orderIds != null) {
            orderIds.stream().filter(Objects::nonNull).forEach(ids::add);
        }
        if (ids.size() > maxOrders) {
            throw problem(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_TOO_MANY_ORDERS",
                    "Receive at most " + maxOrders + " purchase orders in one note.");
        }
        return ids;
    }

    /**
     * Locks and checks the orders, and returns the shares of the received lines. Call before taking a document number,
     * so a refused note uses none.
     */
    List<OrderAllocation.Share> plan(UUID tenantId, Set<UUID> orderIds, UUID supplierId, UUID branchId,
            List<OrderAllocation.Received> received) {
        if (orderIds.isEmpty()) {
            return List.of();
        }
        List<OrderReceiptStore.OrderHead> orders = store.lockOrders(tenantId, orderIds);
        if (orders.size() != orderIds.size()) {
            throw problem(HttpStatus.NOT_FOUND, "PURCHASE_ORDER_NOT_FOUND", "This purchase order doesn't exist.");
        }
        for (OrderReceiptStore.OrderHead o : orders) {
            if (!"ISSUED".equals(o.status())) {
                throw unprocessable("PURCHASE_GRN_ORDER_NOT_OPEN",
                        o.docNo() + " is not an issued order, so goods can't be received against it.");
            }
            if (!o.supplierId().equals(supplierId)) {
                throw unprocessable("PURCHASE_GRN_ORDER_SUPPLIER_MISMATCH",
                        o.docNo() + " is for a different supplier. One note takes the orders of one supplier.");
            }
            if (!o.branchId().equals(branchId)) {
                throw unprocessable("PURCHASE_GRN_ORDER_BRANCH_MISMATCH",
                        o.docNo() + " was ordered for a different branch.");
            }
        }
        List<OrderReceiptStore.OpenLine> open = store.openLines(tenantId, orderIds);
        for (OrderReceiptStore.OrderHead o : orders) {
            if (open.stream().noneMatch(l -> l.orderId().equals(o.id()))) {
                throw unprocessable("PURCHASE_GRN_ORDER_NOTHING_PENDING",
                        "Everything on " + o.docNo() + " has already been received.");
            }
        }
        List<OrderAllocation.Share> shares = OrderAllocation.allocate(received, open.stream()
                .map(l -> new OrderAllocation.Pending(l.orderId(), l.orderLineId(), l.itemId(), l.pendingQty()))
                .toList());
        if (shares.isEmpty()) {
            throw unprocessable("PURCHASE_GRN_ORDER_NO_MATCH",
                    "None of the medicines received is pending on the chosen orders.");
        }
        return shares;
    }

    void release(UUID tenantId, UUID receiptId) {
        store.deleteShares(tenantId, receiptId);
    }

    void record(UUID tenantId, UUID receiptId, List<OrderAllocation.Share> shares, UUID userId, Instant now) {
        for (OrderAllocation.Share s : shares) {
            store.insertShare(tenantId, receiptId, s.lineNo(), s.orderId(), s.orderLineId(), s.qty(), userId, now);
        }
    }

    List<OrderReceiptStore.OrderRef> of(UUID tenantId, UUID receiptId) {
        return store.ordersOf(tenantId, receiptId);
    }

    /** The quantity of a received line that counts against an order. */
    static BigDecimal counts(BigDecimal received, BigDecimal damaged) {
        return received.subtract(damaged);
    }

    private static MarunthagamException unprocessable(String code, String message) {
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }

    private static MarunthagamException problem(HttpStatus status, String code, String message) {
        return new MarunthagamException(status, code, message).setProperty("field", "purchaseOrderIds");
    }
}
