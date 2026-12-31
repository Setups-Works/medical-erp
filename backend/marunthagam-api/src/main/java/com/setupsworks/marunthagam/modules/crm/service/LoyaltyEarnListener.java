package com.setupsworks.marunthagam.modules.crm.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.modules.sales.api.SalePosted;

/** Points are added after the bill is saved, in their own transaction: a fault here never stops billing. */
@Component
class LoyaltyEarnListener {

    private static final Logger log = LoggerFactory.getLogger(LoyaltyEarnListener.class);

    private final LoyaltyLedgerService ledger;
    private final TransactionTemplate tx;

    LoyaltyEarnListener(LoyaltyLedgerService ledger, PlatformTransactionManager manager) {
        this.ledger = ledger;
        this.tx = new TransactionTemplate(manager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener
    void on(SalePosted event) {
        try {
            tx.executeWithoutResult(s -> ledger.earn(event.tenantId(), event.invoiceId()));
        } catch (RuntimeException e) {
            log.warn("Couldn't add loyalty points for invoice {}", event.invoiceId(), e);
        }
    }
}
