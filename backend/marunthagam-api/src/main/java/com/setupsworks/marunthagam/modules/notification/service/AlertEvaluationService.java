package com.setupsworks.marunthagam.modules.notification.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.AlertRules;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.notification.repository.AlertDeliveryStore;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Raises the five alerts (NTF-05) for one business: for each {@link AlertSource} whose rule is on, scans, claims each
 * finding's key, then notifies its recipients. Claim and notices share one transaction per source, so a failure rolls
 * both back and the next run tries again; one source failing never stops the others. A notice is not a business
 * record, so nothing here is audited.
 */
@Service
@EnableConfigurationProperties(AlertEvaluationProperties.class)
public class AlertEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(AlertEvaluationService.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final List<AlertSource> sources;
    private final AlertRules rules;
    private final AlertDeliveryStore deliveries;
    private final InAppNotifier notifier;
    private final AlertEvaluationProperties properties;
    private final TransactionTemplate transactions;
    private final Clock clock;

    AlertEvaluationService(List<AlertSource> sources, AlertRules rules, AlertDeliveryStore deliveries,
            InAppNotifier notifier, AlertEvaluationProperties properties, PlatformTransactionManager manager,
            Clock clock) {
        this.sources = sources;
        this.rules = rules;
        this.deliveries = deliveries;
        this.notifier = notifier;
        this.properties = properties;
        this.transactions = new TransactionTemplate(manager);
        this.clock = clock;
    }

    /** Runs every source for the business ({@code TenantContext} must already be that business); returns the number of new findings delivered. */
    public int evaluate(UUID tenantId) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, ZONE);
        int delivered = 0;
        for (AlertSource source : sources) {
            try {
                Integer n = transactions.execute(status -> evaluate(source, tenantId, today, now));
                delivered += n == null ? 0 : n;
            } catch (RuntimeException e) {
                log.error("alert {} failed for tenant {}", source.code(), tenantId, e);
            }
        }
        return delivered;
    }

    private int evaluate(AlertSource source, UUID tenantId, LocalDate today, Instant now) {
        AlertRules.Rule rule = rules.effective(tenantId, source.code());
        if (!rule.enabled()) {
            return 0;
        }
        int delivered = 0;
        for (AlertSource.Finding f : source.scan(tenantId, rule.threshold(), today, now)) {
            if (delivered >= properties.maxPerSource()) {
                break; // the rest are still unclaimed and follow on the next run
            }
            if (f.recipients().isEmpty() || !deliveries.claim(tenantId, source.code(), f.key(), now)) {
                continue;
            }
            f.recipients().forEach(user -> notifier.notify(user, f.notice()));
            delivered++;
        }
        return delivered;
    }
}
