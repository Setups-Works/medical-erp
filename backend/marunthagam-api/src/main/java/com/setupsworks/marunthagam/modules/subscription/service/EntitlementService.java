package com.setupsworks.marunthagam.modules.subscription.service;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.subscription.api.EntitlementGuard;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore;
import com.setupsworks.marunthagam.security.TenantContext;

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
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_LIMIT_REACHED",
                    "Your plan allows " + limit + " " + what + ". Contact Marunthagam to move to a bigger plan.")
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
