package com.setupsworks.marunthagam.modules.platform.service;

import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every hour: remind staff of break-glass uses nobody has reviewed (SEC-06). */
@Component
class BreakGlassReminderJob {

    private static final Logger log = LoggerFactory.getLogger(BreakGlassReminderJob.class);

    private final BreakGlassReminderService reminders;
    private final boolean enabled;

    BreakGlassReminderJob(BreakGlassReminderService reminders, @Value("${meno.platform.break-glass-reminder.enabled:true}") boolean enabled) {
        this.reminders = reminders;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${meno.platform.break-glass-reminder.cron:0 15 * * * *}", zone = "Asia/Kolkata")
    void run() {
        if (!enabled) {
            return;
        }
        try {
            int n = TenantContext.callAsSystem(reminders::remind);
            if (n > 0) {
                log.info("break-glass review reminders raised: {}", n);
            }
        } catch (RuntimeException e) {
            log.error("break-glass reminder failed", e);
        }
    }
}
