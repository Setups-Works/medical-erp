package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Setting;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Unreviewed;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reminds staff of a break-glass use nobody has reviewed (SEC-06). Once the use is older than the setting {@code break_glass_review_hours} (0 = never remind) it raises a HIGH security alert and does so again each
 * interval until someone reviews it. It runs as the system, from a scheduled job; the alert shows on /platform/security. Writes the alert itself, so it needs no staff member.
 */
@Service
public class BreakGlassReminderService {

    public static final String RULE = "BREAK_GLASS_UNREVIEWED";
    private static final String SETTING = "break_glass_review_hours";

    private final PrivilegedStore store;
    private final SecurityStore security;
    private final Clock clock;

    BreakGlassReminderService(PrivilegedStore store, SecurityStore security, Clock clock) {
        this.store = store;
        this.security = security;
        this.clock = clock;
    }

    /** Raises the reminders that are due and returns how many. */
    @Transactional
    public int remind() {
        int hours = store.setting(SETTING).map(Setting::value).orElse(0);
        if (hours <= 0) {
            return 0;
        }
        Instant now = clock.instant();
        Duration wait = Duration.ofHours(hours);
        int raised = 0;
        for (Unreviewed u : store.unreviewedDue(now.minus(wait), now.minus(wait))) {
            security.insertAlert(UUID.randomUUID(), RULE, "HIGH", now, u.staffName(), null, 1,
                    "The break-glass use on " + u.at() + " by " + u.staffName() + " (" + u.reason() + ") has not been reviewed after " + hours + " hours.");
            store.markReminded(u.id(), now);
            raised++;
        }
        return raised;
    }
}
