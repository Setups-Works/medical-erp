package com.setupsworks.marunthagam.modules.subscription.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore.Row;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Licence state (PLT-40), from the business's own plan row: amber when the plan ends within the warn days or has ended
 * and is in its grace days, red once the grace days are over. No plan at all is amber. Expiry is not enforced yet
 * (LIC-06), so this is a warning and nothing is blocked. The fix is the Subscription page.
 */
@Component
@Order(50)
class LicenceHealthProbe implements TenantHealthProbe {

    static final String CODE = "LICENCE";
    static final String TITLE = "Licence";
    private static final String FIX_PERMISSION = "subscription.plan.view";
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final String HINT = "Open Subscription to renew or choose a plan.";

    private final SubscriptionStore store;

    LicenceHealthProbe(SubscriptionStore store) {
        this.store = store;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String title() {
        return TITLE;
    }

    @Override
    @Transactional(readOnly = true)
    public HealthCheck check(UUID tenantId, Instant now, Thresholds t) {
        Row sub = store.find(tenantId).orElse(null);
        if (sub == null) {
            return new HealthCheck(CODE, TITLE, Status.WARNING, 0, null, "This business has no plan yet.", HINT,
                    List.of(), "Open Subscription", "/admin/subscription", FIX_PERMISSION);
        }
        LocalDate today = now.atZone(ZONE).toLocalDate();
        long daysLeft = ChronoUnit.DAYS.between(today, sub.endsOn());
        String what = sub.planName() + (sub.trial() ? " (trial)" : "");
        Instant endsAt = sub.endsOn().atStartOfDay(ZONE).toInstant();
        List<Item> items = List.of(new Item(what, endsAt, "Ends on " + DAY.format(sub.endsOn())));
        if (daysLeft >= 0 && daysLeft > t.licenceWarnDays()) {
            return new HealthCheck(CODE, TITLE, Status.OK, 0, null,
                    "Your " + what + " plan runs until " + DAY.format(sub.endsOn()) + " (" + daysLeft + " days left).",
                    null, items, null, null, null);
        }
        if (daysLeft >= 0) {
            return new HealthCheck(CODE, TITLE, Status.WARNING, 1, endsAt,
                    "Your " + what + " plan ends on " + DAY.format(sub.endsOn()) + " ("
                            + (daysLeft == 0 ? "today" : daysLeft + (daysLeft == 1 ? " day left" : " days left")) + ").",
                    HINT, items, "Open Subscription", "/admin/subscription", FIX_PERMISSION);
        }
        long late = -daysLeft;
        boolean inGrace = late <= sub.graceDays();
        return new HealthCheck(CODE, TITLE, Status.CRITICAL, 1, endsAt,
                "Your " + what + " plan ended on " + DAY.format(sub.endsOn()) + ". "
                        + (inGrace ? (sub.graceDays() - late) + " grace days are left." : "The grace days are over."),
                HINT, items, "Open Subscription", "/admin/subscription", FIX_PERMISSION);
    }
}
