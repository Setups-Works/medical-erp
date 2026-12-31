package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.api.PermissionHolders;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyLicence;
import com.setupsworks.marunthagam.modules.party.repository.PartyLicenceRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tells the people who keep suppliers and customers that a party's licence is running out. One notice per licence,
 * expiry date and reminder day, even if the job runs twice or misses a day. A notice is not a business record, so it
 * is not audited.
 */
@Service
@EnableConfigurationProperties(LicenceReminderProperties.class)
public class LicenceReminderService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final PartyLicenceRepository licences;
    private final PermissionHolders holders;
    private final InAppNotifier notifier;
    private final LicenceReminderProperties properties;
    private final Clock clock;

    LicenceReminderService(PartyLicenceRepository licences, PermissionHolders holders, InAppNotifier notifier,
            LicenceReminderProperties properties, Clock clock) {
        this.licences = licences;
        this.holders = holders;
        this.notifier = notifier;
        this.properties = properties;
        this.clock = clock;
    }

    /** Sends what is due today for the current business; returns the number of licences mentioned. */
    @Transactional
    public int remind() {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZONE);
        List<Integer> days = properties.days().stream().filter(d -> d >= 0 && d <= 365).sorted().toList();
        if (days.isEmpty()) {
            return 0;
        }
        int sent = 0;
        for (PartyLicence l : licences.findExpiring(tenantId, today, today.plusDays(days.getLast()))) {
            long left = ChronoUnit.DAYS.between(today, l.getValidTo());
            int due = days.stream().filter(d -> d >= left).findFirst().orElseThrow();
            if (licences.claimReminder(tenantId, l.getId(), l.getValidTo(), due, clock.instant()) == 0) {
                continue;
            }
            Party party = l.getParty();
            boolean supplier = party.isSupplier();
            String title = cut("Licence expiring: " + party.getName(), 120);
            var notice = new InAppNotifier.Notice("LICENCE_EXPIRY", InAppNotifier.Severity.WARNING, title,
                    cut("Licence " + l.getNumber() + " is valid until " + DATE.format(l.getValidTo()) + ".", 500),
                    "/masters/" + (supplier ? "suppliers" : "customers") + "/detail?id=" + party.getId());
            holders.activeUserIds(tenantId, supplier ? PartyPermissions.SUPPLIER_CREATE : PartyPermissions.CUSTOMER_CREATE)
                    .forEach(user -> notifier.notify(user, notice));
            sent++;
        }
        return sent;
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max).strip();
    }
}
