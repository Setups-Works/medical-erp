package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Notice;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Severity;
import com.setupsworks.marunthagam.modules.tenancy.repository.LicenceAlertStore;

import org.springframework.stereotype.Service;

/**
 * LICENCE_EXPIRY (NTF-05): the business's own licences (drug, FSSAI, narcotic) that end within the business's number of
 * days. Two notices per licence and end date: one while it is running out, one (critical) once it has expired. A
 * renewed licence has a new end date, so it is watched afresh. Suppliers' and customers' licences are not here: the
 * party module reminds about those (PTY-19). Tells the people who manage firms.
 */
@Service
class LicenceExpiryAlertSource implements AlertSource {

    static final String CODE = "LICENCE_EXPIRY";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final LicenceAlertStore store;
    private final AlertRecipients recipients;

    LicenceExpiryAlertSource(LicenceAlertStore store, AlertRecipients recipients) {
        this.store = store;
        this.recipients = recipients;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<Finding> scan(UUID tenantId, Integer threshold, LocalDate today, Instant now) {
        if (threshold == null) {
            return List.of();
        }
        List<LicenceAlertStore.RunningOut> licences = store.endingBy(tenantId, today.plusDays(threshold));
        if (licences.isEmpty()) {
            return List.of();
        }
        List<UUID> people = recipients.holdersOf(tenantId, FirmService.MANAGE);
        return licences.stream().map(l -> {
            boolean expired = l.validTo().isBefore(today);
            String what = l.kind().toLowerCase(Locale.ROOT).replace('_', ' ') + " licence " + l.number();
            String where = l.branchName() == null ? l.companyName() : l.companyName() + ", " + l.branchName();
            return new Finding(l.licenceId() + ":" + l.validTo() + ":" + (expired ? "expired" : "expiring"), people,
                    new Notice(CODE, expired ? Severity.CRITICAL : Severity.WARNING,
                            AlertSource.cut((expired ? "Licence expired: " : "Licence expiring: ") + what, 120),
                            AlertSource.cut("The " + what + " (" + where + ") " + (expired ? "expired on " : "is valid until ")
                                    + DATE.format(l.validTo()) + ".", 500),
                            "/compliance/licences"));
        }).toList();
    }
}
