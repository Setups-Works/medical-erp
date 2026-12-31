package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;

import com.setupsworks.marunthagam.modules.platform.api.PlatformChangeLog;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link PlatformChangeLog} over the platform module's change table. */
@Service
class PlatformChangeLogService implements PlatformChangeLog {

    private final ReleaseStore store;
    private final PlatformAccess access;
    private final Clock clock;

    PlatformChangeLogService(ReleaseStore store, PlatformAccess access, Clock clock) {
        this.store = store;
        this.access = access;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String action, String subject, String summary) {
        store.logChange(access.requireUserId(), action, subject, summary, clock.instant());
    }
}
