package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.platform.repository.DisclosureStore;
import com.setupsworks.marunthagam.modules.platform.repository.DisclosureStore.Credit;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The hall of fame (SEC-16), the staff side: record who reported a vulnerability, and publish the credit once the issue
 * is fixed and the reporter agrees to be named. Needs platform.security.view / .manage; every change is a
 * platform_change row. A credit is never deleted: unpublish it.
 */
@Service
public class DisclosureCreditService {

    static final String VIEW = "platform.security.view";
    static final String MANAGE = "platform.security.manage";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final int LIST_LIMIT = 200;
    private static final Pattern HTTPS = Pattern.compile("^https://[^\\s]{3,190}$");

    private final DisclosureStore store;
    private final SecurityStore security;
    private final ReleaseStore changes;
    private final PlatformAccess access;
    private final Clock clock;

    DisclosureCreditService(DisclosureStore store, SecurityStore security, ReleaseStore changes, PlatformAccess access,
            Clock clock) {
        this.store = store;
        this.security = security;
        this.changes = changes;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Credit> list() {
        access.require(VIEW);
        return store.all(LIST_LIMIT);
    }

    @Transactional
    public Credit create(String name, String link, String title, String severity, LocalDate reportedOn, LocalDate fixedOn,
            boolean published) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Checked c = check(name, link, title, severity, reportedOn, fixedOn, published);
        UUID id = Uuids.v7();
        store.insert(id, c.name, c.link, c.title, severity, reportedOn, fixedOn, published, staff, clock.instant());
        changes.logChange(staff, "DISCLOSURE_CREDIT_ADD", id.toString(),
                "Recorded a reporter credit: " + c.title + (published ? " (published)" : ""), clock.instant());
        return credit(id);
    }

    @Transactional
    public Credit update(UUID id, long version, String name, String link, String title, String severity,
            LocalDate reportedOn, LocalDate fixedOn, boolean published) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Credit before = credit(id);
        Checked c = check(name, link, title, severity, reportedOn, fixedOn, published);
        if (!store.update(id, version, c.name, c.link, c.title, severity, reportedOn, fixedOn, published, staff, clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this. Reload and try again.");
        }
        String what = before.published() != published ? (published ? "Published" : "Unpublished") : "Changed";
        changes.logChange(staff, "DISCLOSURE_CREDIT_UPDATE", id.toString(), what + " the reporter credit: " + c.title, clock.instant());
        return credit(id);
    }

    private record Checked(String name, String link, String title) {
    }

    private Checked check(String name, String link, String title, String severity, LocalDate reportedOn, LocalDate fixedOn,
            boolean published) {
        if (security.severities().stream().noneMatch(s -> s.code().equals(severity))) {
            throw bad("SECURITY_SEVERITY_UNKNOWN", "Choose a severity.", "severity");
        }
        LocalDate today = clock.instant().atZone(IST).toLocalDate();
        if (reportedOn.isAfter(today) || (fixedOn != null && fixedOn.isAfter(today))) {
            throw bad("SECURITY_DATE_FUTURE", "The date can't be in the future.", reportedOn.isAfter(today) ? "reportedOn" : "fixedOn");
        }
        if (fixedOn != null && fixedOn.isBefore(reportedOn)) {
            throw bad("DISCLOSURE_FIXED_BEFORE_REPORTED", "It can't be fixed before it was reported.", "fixedOn");
        }
        if (published && fixedOn == null) {
            throw bad("DISCLOSURE_FIX_REQUIRED", "Only a fixed issue can be credited. Enter the day it was fixed.", "fixedOn");
        }
        String cleanLink = link == null || link.isBlank() ? null : link.strip();
        if (cleanLink != null && !HTTPS.matcher(cleanLink).matches()) {
            throw bad("DISCLOSURE_LINK_INVALID", "Use a link that starts with https://.", "reporterLink");
        }
        return new Checked(name.strip(), cleanLink, title.strip());
    }

    private Credit credit(UUID id) {
        return store.credit(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "DISCLOSURE_CREDIT_NOT_FOUND", "That credit doesn't exist."));
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}
