package com.setupsworks.marunthagam.modules.subscription.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Safe on every instance: each invoice is locked and a payment id is recorded once. */
@Component
class PaymentReconciliationJob {

    private final OnlinePaymentService payments;

    PaymentReconciliationJob(OnlinePaymentService payments) {
        this.payments = payments;
    }

    @Scheduled(cron = "${meno.platform-billing.gateway.reconcile-cron:0 */15 * * * *}")
    void run() {
        payments.reconcile();
    }
}
