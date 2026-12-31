package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.api.PrivilegedActions;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Action;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The gate every privileged staff action passes (SEC-06). With the switches off (the default) it lets the action
 * through; with "elevation_enforced" the person needs an approved, unexpired elevation for the action, and with
 * "two_person_enforced" a destructive action needs a second person's approval, used once. A break-glass session passes
 * both and every pass is written down. Call it inside the action's own transaction so a refused action changes nothing.
 */
@Service
public class PrivilegedGate implements PrivilegedActions {

    private final PrivilegedStore store;
    private final ReleaseStore changes;
    private final PlatformAccess access;
    private final Clock clock;

    PrivilegedGate(PrivilegedStore store, ReleaseStore changes, PlatformAccess access, Clock clock) {
        this.store = store;
        this.changes = changes;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void require(String actionCode, UUID subjectId, String subjectLabel) {
        Action action = store.action(actionCode).orElse(null);
        if (action == null) {
            return;
        }
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        boolean elevation = enforced("elevation_enforced") && action.elevationRequired();
        boolean twoPerson = enforced("two_person_enforced") && action.twoPerson();
        if (!elevation && !twoPerson) {
            return;
        }
        if (access.isBreakGlass()) {
            changes.logChange(staff, "BREAK_GLASS_ACTION", actionCode, "Break-glass: " + action.label() + " on " + subjectLabel, now);
            return;
        }
        if (elevation && !store.activeElevation(staff, actionCode, now)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PRIVILEGED_ELEVATION_REQUIRED",
                    "This needs an approved elevation: " + action.label() + ". Ask for one on Privileged access.");
        }
        if (twoPerson && !store.consumeApproval(staff, actionCode, subjectId, now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_APPROVAL_REQUIRED",
                    "A second person must approve this first: " + action.label() + " (" + subjectLabel
                            + "). Ask for approval on Privileged access.");
        }
    }

    private boolean enforced(String code) {
        return store.setting(code).map(s -> s.value() == 1).orElse(false);
    }
}
