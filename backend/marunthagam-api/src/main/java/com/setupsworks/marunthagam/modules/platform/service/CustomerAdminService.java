package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.platform.repository.BusinessStore;
import com.setupsworks.marunthagam.modules.platform.repository.BusinessStore.CustomerRow;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The super-admin console's overview (PLT-15, DSH-09): how many businesses, how big, how far through set-up. Read
 * only. Rules (builder's, Prakalya to confirm): "new" means signed up in the last 30 days; "set-up complete" means
 * every required onboarding step that is available today is done.
 */
@Service
public class CustomerAdminService {

    static final String VIEW = "platform.customer.view";
    private static final Duration RECENT = Duration.ofDays(30);
    private static final Set<String> STATUSES = Set.of("ACTIVE", "SUSPENDED");

    public record Business(java.util.UUID id, String name, String code, String status, Instant createdAt, long users,
            long branches, long stepsDone, long stepsTotal, String channel, Instant suspendedAt,
            String suspensionReason) {
    }

    public record BusinessPage(List<Business> items, long total, int page, int size) {
    }

    public record PlatformDashboard(long businesses, long active, long suspended, long joinedLast30Days, long setupComplete,
            long users, long branches) {
    }

    private final BusinessStore store;
    private final PlatformAccess access;
    private final Clock clock;

    CustomerAdminService(BusinessStore store, PlatformAccess access, Clock clock) {
        this.store = store;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BusinessPage customers(String q, String status, int page, int size) {
        access.require(VIEW);
        String query = q == null ? "" : q.trim();
        String st = status == null ? "" : status.trim();
        if (!st.isEmpty() && !STATUSES.contains(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_CUSTOMER_STATUS_INVALID",
                    "Choose Active or Suspended.");
        }
        long required = store.requiredSteps();
        List<Business> items = store.page(query, st, page * size, size).stream().map(r -> view(r, required)).toList();
        return new BusinessPage(items, store.count(query, st), page, size);
    }

    @Transactional(readOnly = true)
    public PlatformDashboard dashboard() {
        access.require(VIEW);
        BusinessStore.Totals t = store.totals(clock.instant().minus(RECENT));
        return new PlatformDashboard(t.businesses(), t.active(), t.suspended(), t.joinedRecently(),
                store.setupComplete(store.requiredSteps()), t.users(), t.branches());
    }

    static Business view(CustomerRow r, long required) {
        return new Business(r.id(), r.name(), r.code(), r.status(), r.createdAt(), r.users(), r.branches(),
                Math.min(r.stepsDone(), required), required, r.channel(), r.suspendedAt(), r.suspensionReason());
    }
}
