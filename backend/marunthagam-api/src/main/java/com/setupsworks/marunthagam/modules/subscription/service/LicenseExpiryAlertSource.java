package com.setupsworks.marunthagam.modules.subscription.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Notice;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Severity;

/** LIC-06 reminders at 30, 15, 7 and 1 days, and once the license has ended. */
@Service
class LicenseExpiryAlertSource implements AlertSource {

    static final String CODE = "LICENSE_EXPIRY";

    private final LicenseStatusService status;
    private final AlertRecipients recipients;

    private final LicenseProperties properties;

    LicenseExpiryAlertSource(LicenseStatusService status, AlertRecipients recipients, LicenseProperties properties) {
        this.properties = properties;
        this.status = status;
        this.recipients = recipients;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<Finding> scan(UUID tenantId, Integer threshold, LocalDate today, Instant now) {
        var plan = status.plan(tenantId);
        if (plan == null || plan.endsOn() == null) {
            return List.of();
        }
        long left = ChronoUnit.DAYS.between(today, plan.endsOn());
        if (left > (threshold == null ? properties.expiringDays() : threshold)) {
            return List.of();
        }
        String title = left < 0 ? "Your license has ended" : "Your license ends in " + left + " days";
        return List.of(new Finding(plan.endsOn() + ":" + LicenseLifecycle.reminder(left, properties.reminderDays()),
                recipients.holdersOf(tenantId, LicenseActivationService.VIEW),
                new Notice(CODE, Severity.WARNING, title, "See the license page to renew.", "/admin/license")));
    }
}
