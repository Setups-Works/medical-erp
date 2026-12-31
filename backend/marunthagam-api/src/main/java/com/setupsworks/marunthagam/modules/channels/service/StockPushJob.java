package com.setupsworks.marunthagam.modules.channels.service;

import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Keeps each channel's stock in step: every enabled channel with an address gets the current figures. */
@Component
class StockPushJob {

    private static final Logger LOG = LoggerFactory.getLogger(StockPushJob.class);

    private final OnlineStore store;
    private final ChannelService channels;
    private final TransactionTemplate tx;

    StockPushJob(OnlineStore store, ChannelService channels, PlatformTransactionManager transactions) {
        this.store = store;
        this.channels = channels;
        this.tx = new TransactionTemplate(transactions);
    }

    @Scheduled(cron = "${meno.channels.stock-push-cron:0 */15 * * * *}", zone = "Asia/Kolkata")
    void run() {
        for (var target : TenantContext.callAsSystem(() -> tx.execute(s -> store.pushTargets()))) {
            try {
                TenantContext.callAs(target.tenantId(), null, () -> tx.execute(s -> {
                    channels.send(target.code());
                    return null;
                }));
            } catch (RuntimeException e) {
                LOG.warn("Stock push failed for one channel: {}", e.getClass().getSimpleName());
            }
        }
    }
}
