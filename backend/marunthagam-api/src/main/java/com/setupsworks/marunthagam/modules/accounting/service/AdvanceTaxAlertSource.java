package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.RoundingMode;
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

import org.springframework.stereotype.Service;

/** ACX-10: one reminder per advance-tax date, when part of the estimate is still to be paid. Nobody is reminded before an estimate is entered: Marunthagam can't know who owes tax. */
@Service
class AdvanceTaxAlertSource implements AlertSource {

    static final String CODE = "ADVANCE_TAX_DUE";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final IncomeTaxService tax;
    private final AlertRecipients recipients;

    AdvanceTaxAlertSource(IncomeTaxService tax, AlertRecipients recipients) {
        this.tax = tax;
        this.recipients = recipients;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<Finding> scan(UUID tenantId, Integer threshold, LocalDate today, Instant now) {
        var due = tax.upcoming(tenantId, today, threshold == null ? 0 : threshold);
        if (due.isEmpty()) {
            return List.of();
        }
        List<UUID> people = recipients.holdersOf(tenantId, IncomeTaxService.VIEW);
        if (people.isEmpty()) {
            return List.of();
        }
        return due.stream().map(u -> new Finding(u.planId() + ":" + u.dueOn(), people, new Notice(CODE, Severity.WARNING, "Advance tax is due by " + DAY.format(u.dueOn()),
                "By your estimate, Rs " + u.toPay().setScale(2, RoundingMode.HALF_UP).toPlainString() + " is still to be paid by then.", "/dashboard/income-tax"))).toList();
    }
}
