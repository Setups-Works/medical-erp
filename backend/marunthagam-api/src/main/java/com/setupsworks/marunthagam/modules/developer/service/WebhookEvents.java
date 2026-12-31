package com.setupsworks.marunthagam.modules.developer.service;

import java.time.Clock;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.developer.repository.WebhookStore;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptRecorded;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptReversed;
import com.setupsworks.marunthagam.modules.purchase.api.PurchasePosted;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseReversed;
import com.setupsworks.marunthagam.modules.sales.api.SalePosted;
import com.setupsworks.marunthagam.modules.sales.api.SalesOrderAnswered;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Queues a message when something happens, in the same transaction, so a bill that is rolled back is never announced and
 * a saved one never forgotten. Only queues: sending is {@link WebhookDelivery}'s, away from the counter.
 */
@Component
class WebhookEvents {

    private final WebhookStore store;
    private final Clock clock;

    WebhookEvents(WebhookStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @EventListener
    void on(SalePosted e) {
        queue(e.tenantId(), "bill.posted", e.invoiceId());
    }

    @EventListener
    void on(SalesOrderAnswered e) {
        queue(e.tenantId(), e.confirmed() ? "order.confirmed" : "order.cancelled", e.orderId());
    }

    @EventListener
    void on(PurchasePosted e) {
        queue(e.tenantId(), "purchase.posted", e.invoiceId());
    }

    @EventListener
    void on(PurchaseReversed e) {
        queue(e.tenantId(), "purchase.reversed", e.invoiceId());
    }

    @EventListener
    void on(CustomerReceiptRecorded e) {
        queue(e.tenantId(), "payment.received", e.receiptId());
    }

    @EventListener
    void on(CustomerReceiptReversed e) {
        queue(e.tenantId(), "payment.reversed", e.receiptId());
    }

    private void queue(UUID tenantId, String event, UUID recordId) {
        store.queue(tenantId, event, recordId, clock.instant());
    }
}
