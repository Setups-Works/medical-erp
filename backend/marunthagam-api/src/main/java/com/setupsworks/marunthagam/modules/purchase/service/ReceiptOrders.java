package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptLine;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptOrderShare;
import com.setupsworks.marunthagam.modules.purchase.domain.OrderAllocation;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptOrderShareRepository.OrderHead;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptOrderShareRepository.OrderRef;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptOrderShareRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.OpenOrderLineRepository.OpenLine;
import com.setupsworks.marunthagam.modules.purchase.repository.OpenOrderLineRepository;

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

    private final GoodsReceiptOrderShareRepository orderShares;
    private final OpenOrderLineRepository openLines;

    ReceiptOrders(GoodsReceiptOrderShareRepository orderShares, OpenOrderLineRepository openLines) {
        this.orderShares = orderShares;
        this.openLines = openLines;
    }

    /** What was chosen, with repeats and blanks dropped; 400 over the limit. */
    Set<UUID> chosen(List<UUID> orderIds, int maxOrders) {
        Set<UUID> ids = new LinkedHashSet<>();
        if (orderIds != null) {
            orderIds.stream().filter(Objects::nonNull).forEach(ids::add);
        }
        if (ids.size() > maxOrders) {
            throw problem(ErrorKind.INVALID, "PURCHASE_GRN_TOO_MANY_ORDERS",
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
        List<OrderHead> orders = orderShares.lockOrders(tenantId, orderIds);
        if (orders.size() != orderIds.size()) {
            throw problem(ErrorKind.NOT_FOUND, "PURCHASE_ORDER_NOT_FOUND", "This purchase order doesn't exist.");
        }
        for (OrderHead o : orders) {
            if (!"ISSUED".equals(o.getStatus())) {
                throw unprocessable("PURCHASE_GRN_ORDER_NOT_OPEN",
                        o.getDocNo() + " is not an issued order, so goods can't be received against it.");
            }
            if (!o.getSupplierId().equals(supplierId)) {
                throw unprocessable("PURCHASE_GRN_ORDER_SUPPLIER_MISMATCH",
                        o.getDocNo() + " is for a different supplier. One note takes the orders of one supplier.");
            }
            if (!o.getBranchId().equals(branchId)) {
                throw unprocessable("PURCHASE_GRN_ORDER_BRANCH_MISMATCH",
                        o.getDocNo() + " was ordered for a different branch.");
            }
        }
        List<OpenLine> open = openLines.findLinesOf(tenantId, orderIds);
        for (OrderHead o : orders) {
            if (open.stream().noneMatch(l -> l.getOrderId().equals(o.getId()))) {
                throw unprocessable("PURCHASE_GRN_ORDER_NOTHING_PENDING",
                        "Everything on " + o.getDocNo() + " has already been received.");
            }
        }
        List<OrderAllocation.Share> shares = OrderAllocation.allocate(received, open.stream()
                .map(l -> new OrderAllocation.Pending(l.getOrderId(), l.getOrderLineId(), l.getItemId(),
                        l.getPendingQty()))
                .toList());
        if (shares.isEmpty()) {
            throw unprocessable("PURCHASE_GRN_ORDER_NO_MATCH",
                    "None of the medicines received is pending on the chosen orders.");
        }
        return shares;
    }

    void release(UUID tenantId, UUID receiptId) {
        orderShares.deleteShares(tenantId, receiptId);
    }

    /** {@code lines}: the saved lines of the note, in their order (line 1 first). */
    void record(UUID tenantId, UUID receiptId, List<OrderAllocation.Share> shares, List<GoodsReceiptLine> lines,
            UUID userId, Instant now) {
        orderShares.saveAllAndFlush(shares.stream().map(s -> new GoodsReceiptOrderShare(tenantId, receiptId,
                lines.get(s.lineNo() - 1).getId(), s.orderId(), s.orderLineId(), s.qty(), userId, now)).toList());
    }

    List<OrderRef> of(UUID tenantId, UUID receiptId) {
        return orderShares.findOrders(tenantId, receiptId);
    }

    /** The quantity of a received line that counts against an order. */
    static BigDecimal counts(BigDecimal received, BigDecimal damaged) {
        return received.subtract(damaged);
    }

    private static MarunthagamException unprocessable(String code, String message) {
        return problem(ErrorKind.RULE_VIOLATION, code, message);
    }

    private static MarunthagamException problem(ErrorKind kind, String code, String message) {
        return new MarunthagamException(kind, code, message).setProperty("field", "purchaseOrderIds");
    }
}
