package com.setupsworks.meno.modules.subscription.service;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.subscription.api.EntitlementGuard;
import com.setupsworks.meno.modules.subscription.repository.SubscriptionStore;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the current business's own subscription (row level security) and refuses growth past its limits. */
@Service
class EntitlementService implements EntitlementGuard {

    private final SubscriptionStore store;

    private final LicenseStatusService status;

    EntitlementService(SubscriptionStore store, LicenseStatusService status) {
        this.store = store;
        this.status = status;
    }

    @Override
    @Transactional(readOnly = true)
    public void requireRoomForOneMore(Capacity capacity, long current) {
        var sub = store.find(TenantContext.requireTenantId()).orElse(null);
        if (sub == null) {
            return;
        }
        Integer limit = switch (capacity) {
            case USERS -> sub.maxUsers();
            case BRANCHES -> sub.maxBranches();
            case DEVICES -> sub.maxDevices();
        };
        if (limit != null && current >= limit) {
            String what = capacity.name().toLowerCase(java.util.Locale.ROOT);
            throw new MenoException(HttpStatus.CONFLICT, "SUBSCRIPTION_LIMIT_REACHED",
                    "Your plan allows " + limit + " " + what + ". Contact MENO to move to a bigger plan.")
                    .setProperty("capacity", capacity.name()).setProperty("limit", limit);
        }
    }

    @Override
    public void requireWritableOn(java.time.LocalDate madeOn) {
        status.requireWritableOn(madeOn);
    }

    @Override
    public void requireEdition(String edition) {
        status.requireEdition(edition);
    }

    @Override
    public void requireFeature(String feature) {
        status.requireFeature(feature);
    }
}
