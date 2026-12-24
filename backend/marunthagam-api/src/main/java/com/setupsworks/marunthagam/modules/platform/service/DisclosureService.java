package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.platform.repository.DisclosureStore;
import com.setupsworks.marunthagam.modules.platform.repository.DisclosureStore.Credit;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Responsible disclosure, the public side (SEC-16): the machine-readable {@code security.txt} (RFC 9116) and the page
 * behind it with the policy, the response times, the fix targets and the hall of fame. The fix targets are the same
 * patch days the findings register uses ({@code security_severity}), so what we promise outside is what we track inside.
 * Reads only; no tenant data.
 */
@Service
public class DisclosureService {

    @io.swagger.v3.oas.annotations.media.Schema(name = "DisclosureFixTarget")
    public record FixTarget(String severity, String label, int days) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "DisclosureHallOfFameEntry")
    public record HallOfFameEntry(String reporterName, String reporterLink, String title, String severity,
            LocalDate fixedOn) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "DisclosurePolicy")
    public record Policy(String contactEmail, String securityTxtUrl, int acknowledgeDays, int triageDays,
            List<FixTarget> fixTargets, List<String> scope, List<String> outOfScope, List<String> howToReport,
            boolean safeHarbour, List<String> safeHarbourText, List<HallOfFameEntry> hallOfFame) {
    }

    private static final DateTimeFormatter EXPIRES = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'00:00:00'Z'");

    private final DisclosureProperties properties;
    private final DisclosureStore store;
    private final SecurityStore security;
    private final Clock clock;

    DisclosureService(DisclosureProperties properties, DisclosureStore store, SecurityStore security, Clock clock) {
        this.properties = properties;
        this.store = store;
        this.security = security;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Policy policy() {
        var p = properties;
        List<FixTarget> targets = security.severities().stream()
                .map(s -> new FixTarget(s.code(), s.label(), s.patchDays())).toList();
        List<HallOfFameEntry> fame = store.published().stream().map(DisclosureService::entry).toList();
        return new Policy(p.contact().isEmpty() ? null : p.contact(), available() ? p.baseUrl() + "/.well-known/security.txt" : null,
                p.acknowledgeDays(), p.triageDays(), targets, p.scope(), p.outOfScope(), p.howToReport(),
                p.safeHarbourEnabled() && !p.safeHarbour().isEmpty(), p.safeHarbourEnabled() ? p.safeHarbour() : List.of(), fame);
    }

    private static HallOfFameEntry entry(Credit c) {
        return new HallOfFameEntry(c.reporterName(), c.reporterLink(), c.title(), c.severity(), c.fixedOn());
    }

    /** security.txt needs a contact and the public address to name itself; without them nothing is served (404). */
    private boolean available() {
        return !properties.contact().isEmpty() && !properties.baseUrl().isEmpty();
    }

    /** The file, per RFC 9116: Contact and Expires, then the optional fields we can fill. Expires moves with the clock. */
    public String securityTxt() {
        if (!available()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "DISCLOSURE_NOT_CONFIGURED", "No security contact is set up yet.");
        }
        var p = properties;
        List<String> lines = new ArrayList<>();
        lines.add("# How to report a security problem in Marunthagam. See the policy for what is in scope.");
        lines.add("Contact: mailto:" + p.contact());
        lines.add("Expires: " + EXPIRES.format(clock.instant().atZone(ZoneOffset.UTC).plusDays(p.validityDays())));
        lines.add("Preferred-Languages: " + p.languages());
        lines.add("Canonical: " + p.baseUrl() + "/.well-known/security.txt");
        lines.add("Policy: " + p.baseUrl() + "/security/disclosure/");
        lines.add("Acknowledgments: " + p.baseUrl() + "/security/disclosure/#hall-of-fame");
        if (!p.encryptionUrl().isEmpty()) {
            lines.add("Encryption: " + p.encryptionUrl());
        }
        return String.join("\n", lines) + "\n";
    }
}
