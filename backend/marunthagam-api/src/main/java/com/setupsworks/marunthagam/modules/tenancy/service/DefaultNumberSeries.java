package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.repository.BranchRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.NumberSeriesStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gives every branch a number series per document type in each open year, so nobody has to remember to set them up before
 * the first bill. Called when a branch or a year is saved, in that transaction. Adds only what is missing; the owner
 * changes a prefix on Number series until its first number is issued.
 */
@Component
class DefaultNumberSeries {

    private final BranchRepository branches;
    private final NumberSeriesStore series;
    private final AuditRecorder audit;
    private final Clock clock;

    DefaultNumberSeries(BranchRepository branches, NumberSeriesStore series, AuditRecorder audit, Clock clock) {
        this.branches = branches;
        this.series = series;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void addMissing(UUID tenantId) {
        branches.flush(); // the function reads the branch and the year just saved
        int added = series.addDefaults(tenantId, TenantContext.userId().orElse(null), clock.instant());
        if (added > 0) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.NUMBER_SERIES, null,
                    "Added " + added + " number series to start with").after(Map.of("added", added)));
        }
    }
}
