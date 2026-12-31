package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.repository.StatusStore;
import com.setupsworks.marunthagam.modules.platform.repository.StatusStore.Notice;
import com.setupsworks.marunthagam.modules.platform.repository.StatusStore.Update;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The public status page and the in-app banner (ADM-16), read only. Overall status is derived: an open major incident
 * is an outage, any other open incident is degraded, a running maintenance window is maintenance, otherwise all is
 * well. Whether a maintenance window is upcoming, running or over is read from the clock.
 */
@Service
public class StatusService {

    @io.swagger.v3.oas.annotations.media.Schema(name = "StatusPublicNotice")
    public record PublicNotice(UUID id, String kind, String title, String impact, String state, String phase,
            Instant startsAt, Instant endsAt, List<Update> updates) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "StatusPage")
    public record Page(String overall, Instant generatedAt, int maintenanceLeadHours, int bannerHours,
            List<PublicNotice> active, List<PublicNotice> upcoming, List<PublicNotice> history) {
    }

    private final StatusStore store;
    private final StatusProperties props;
    private final Clock clock;

    StatusService(StatusStore store, StatusProperties props, Clock clock) {
        this.store = store;
        this.props = props;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page page() {
        Instant now = clock.instant();
        List<PublicNotice> active = new ArrayList<>();
        List<PublicNotice> upcoming = new ArrayList<>();
        List<PublicNotice> history = new ArrayList<>();
        for (Notice n : store.published(now.minus(Duration.ofDays(props.historyDays())))) {
            PublicNotice p = toPublic(n, now);
            switch (p.phase()) {
                case "UPCOMING" -> upcoming.add(p);
                case "IN_PROGRESS", "INVESTIGATING", "IDENTIFIED", "MONITORING" -> active.add(p);
                default -> history.add(p);
            }
        }
        upcoming.sort(Comparator.comparing(PublicNotice::startsAt));
        return new Page(overall(active), now, props.maintenanceLeadHours(), props.bannerHours(), active, upcoming, history);
    }

    /** INCIDENT: its state. MAINTENANCE: CANCELLED, or UPCOMING / IN_PROGRESS / COMPLETED by the clock. */
    static String phase(Notice n, Instant now) {
        if (n.kind().equals("INCIDENT") || n.state().equals("CANCELLED")) {
            return n.state();
        }
        return now.isBefore(n.startsAt()) ? "UPCOMING" : now.isBefore(n.endsAt()) ? "IN_PROGRESS" : "COMPLETED";
    }

    private static PublicNotice toPublic(Notice n, Instant now) {
        return new PublicNotice(n.id(), n.kind(), n.title(), n.impact(), n.state(), phase(n, now), n.startsAt(), n.endsAt(), n.updates());
    }

    private static String overall(List<PublicNotice> active) {
        if (active.stream().anyMatch(p -> p.kind().equals("INCIDENT") && p.impact().equals("MAJOR"))) {
            return "OUTAGE";
        }
        if (active.stream().anyMatch(p -> p.kind().equals("INCIDENT"))) {
            return "DEGRADED";
        }
        return active.isEmpty() ? "OPERATIONAL" : "MAINTENANCE";
    }
}
