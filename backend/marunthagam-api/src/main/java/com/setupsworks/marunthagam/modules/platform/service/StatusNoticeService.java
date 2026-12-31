package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.modules.platform.repository.StatusStore;
import com.setupsworks.marunthagam.modules.platform.repository.StatusStore.Notice;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Incidents and planned maintenance (ADM-16), the staff side. Needs platform.security.view / .manage; every change is a
 * platform_change row. A notice is never deleted: unpublish it. Planned maintenance can only be published when it starts
 * at least {@code maintenance-lead-hours} (72) from now, so customers always get the notice period.
 */
@Service
public class StatusNoticeService {

    static final String VIEW = "platform.security.view";
    static final String MANAGE = "platform.security.manage";
    private static final int LIST_LIMIT = 200;
    private static final Set<String> KINDS = Set.of("INCIDENT", "MAINTENANCE");
    private static final Set<String> IMPACTS = Set.of("NONE", "MINOR", "MAJOR");
    private static final Set<String> INCIDENT_STATES = Set.of("INVESTIGATING", "IDENTIFIED", "MONITORING", "RESOLVED");
    private static final Set<String> MAINTENANCE_STATES = Set.of("SCHEDULED", "CANCELLED");

    private final StatusStore store;
    private final StatusProperties props;
    private final ReleaseStore changes;
    private final PlatformAccess access;
    private final Clock clock;

    StatusNoticeService(StatusStore store, StatusProperties props, ReleaseStore changes, PlatformAccess access, Clock clock) {
        this.store = store;
        this.props = props;
        this.changes = changes;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Notice> list() {
        access.require(VIEW);
        return store.all(LIST_LIMIT);
    }

    @Transactional
    public Notice create(String kind, String title, String impact, Instant startsAt, Instant endsAt, boolean published, String message) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        if (!KINDS.contains(kind)) {
            throw bad("STATUS_KIND_UNKNOWN", "Choose incident or maintenance.", "kind");
        }
        Window w = window(kind, startsAt, endsAt, now);
        checkImpact(impact);
        checkLead(kind, published, true, w.start, null, now);
        UUID id = Uuids.v7();
        String state = kind.equals("INCIDENT") ? "INVESTIGATING" : "SCHEDULED";
        store.insert(id, kind, title.strip(), impact, state, w.start, w.end, published, staff, now);
        store.firstUpdate(Uuids.v7(), id, state, message.strip(), staff, now);
        changes.logChange(staff, "STATUS_NOTICE_ADD", id.toString(), "Recorded " + kind.toLowerCase() + ": " + title.strip()
                + (published ? " (published)" : ""), now);
        return notice(id);
    }

    @Transactional
    public Notice update(UUID id, long version, String title, String impact, Instant startsAt, Instant endsAt, boolean published) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Notice before = notice(id);
        checkImpact(impact);
        // An incident is closed by an update, not by editing its end.
        Window w = before.kind().equals("INCIDENT") ? new Window(startsAt == null ? before.startsAt() : startsAt, before.endsAt())
                : window(before.kind(), startsAt, endsAt, now);
        if (before.kind().equals("INCIDENT") && w.start.isAfter(now)) {
            throw bad("STATUS_DATE_FUTURE", "An incident can't start in the future.", "startsAt");
        }
        checkLead(before.kind(), published, !before.published(), w.start, before, now);
        if (!store.update(id, version, title.strip(), impact, w.start, w.end, published, staff, now)) {
            throw conflict();
        }
        String what = before.published() != published ? (published ? "Published" : "Unpublished") : "Changed";
        changes.logChange(staff, "STATUS_NOTICE_UPDATE", id.toString(), what + " " + before.kind().toLowerCase() + ": " + title.strip(), now);
        return notice(id);
    }

    @Transactional
    public Notice addUpdate(UUID id, long version, String state, String message) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Notice n = notice(id);
        boolean incident = n.kind().equals("INCIDENT");
        if (!(incident ? INCIDENT_STATES : MAINTENANCE_STATES).contains(state)) {
            throw bad("STATUS_STATE_INVALID", incident ? "Choose investigating, identified, monitoring or resolved."
                    : "A maintenance window is scheduled or cancelled.", "state");
        }
        if (incident && n.state().equals("RESOLVED")) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "STATUS_ALREADY_RESOLVED", "This incident is resolved. Record a new incident instead.");
        }
        if (!incident && (n.state().equals("CANCELLED") || !now.isBefore(n.endsAt()))) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "STATUS_MAINTENANCE_ENDED", "This maintenance window is over or cancelled.");
        }
        Instant end = incident && state.equals("RESOLVED") ? now : null;
        if (!store.addUpdate(id, version, Uuids.v7(), state, message.strip(), end, staff, now)) {
            throw conflict();
        }
        changes.logChange(staff, "STATUS_NOTICE_UPDATE", id.toString(), "Posted an update (" + state.toLowerCase() + ") on: " + n.title(), now);
        return notice(id);
    }

    private record Window(Instant start, Instant end) {
    }

    private Window window(String kind, Instant startsAt, Instant endsAt, Instant now) {
        if (startsAt == null) {
            throw bad("STATUS_SCHEDULE_REQUIRED", "Enter when it starts.", "startsAt");
        }
        if (kind.equals("INCIDENT")) {
            if (startsAt.isAfter(now)) {
                throw bad("STATUS_DATE_FUTURE", "An incident can't start in the future.", "startsAt");
            }
            return new Window(startsAt, null);
        }
        if (endsAt == null) {
            throw bad("STATUS_SCHEDULE_REQUIRED", "Enter when the maintenance ends.", "endsAt");
        }
        if (!endsAt.isAfter(startsAt)) {
            throw bad("STATUS_SCHEDULE_ORDER", "It must end after it starts.", "endsAt");
        }
        return new Window(startsAt, endsAt);
    }

    /** A maintenance window may be published only with the notice period, unless it is already published and its start is unchanged. */
    private void checkLead(String kind, boolean published, boolean isNewOrHidden, Instant start, Notice before, Instant now) {
        if (!kind.equals("MAINTENANCE") || !published) {
            return;
        }
        boolean startMoved = before == null || !before.startsAt().equals(start);
        if ((isNewOrHidden || startMoved) && start.isBefore(now.plus(Duration.ofHours(props.maintenanceLeadHours())))) {
            throw bad("STATUS_NOTICE_TOO_SHORT", "Planned maintenance must be announced at least " + props.maintenanceLeadHours()
                    + " hours ahead.", "startsAt");
        }
    }

    private static void checkImpact(String impact) {
        if (!IMPACTS.contains(impact)) {
            throw bad("STATUS_IMPACT_UNKNOWN", "Choose the impact.", "impact");
        }
    }

    private Notice notice(UUID id) {
        return store.notice(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "STATUS_NOTICE_NOT_FOUND", "That notice doesn't exist."));
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this. Reload and try again.");
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}
