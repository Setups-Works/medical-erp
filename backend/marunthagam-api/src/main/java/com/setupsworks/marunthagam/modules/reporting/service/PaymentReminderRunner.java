package com.setupsworks.marunthagam.modules.reporting.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import com.setupsworks.marunthagam.modules.party.api.PaymentReminders;
import com.setupsworks.marunthagam.modules.party.api.PaymentReminders.DueBill;
import com.setupsworks.marunthagam.modules.party.api.PaymentReminders.Rule;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds, for every party with reminder rules (PTY-21), the open bills that are due in as many days as a rule asks (or
 * sooner, if a day was missed) and hands them to party to send. A bill is mentioned once per rule day, so a run
 * missed for a day catches up and a second run sends nothing. Reads the same open bills as the outstanding pages.
 */
@Service
public class PaymentReminderRunner {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final int MAX_BILLS = 200;

    private final PaymentReminders reminders;
    private final SupplierOutstandingService suppliers;
    private final CustomerOutstandingService customers;
    private final Clock clock;

    PaymentReminderRunner(PaymentReminders reminders, SupplierOutstandingService suppliers,
            CustomerOutstandingService customers, Clock clock) {
        this.reminders = reminders;
        this.suppliers = suppliers;
        this.customers = customers;
        this.clock = clock;
    }

    /** Sends what is due today for the current business; returns the number of reminders sent. */
    @Transactional
    public int run() {
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZONE);
        int sent = 0;
        for (Rule rule : reminders.enabledRules()) {
            List<DueBill> due = new ArrayList<>();
            if ("SUPPLIER".equals(rule.partyType())) {
                suppliers.compute(rule.partyId(), today, null, 0, MAX_BILLS).bills()
                        .forEach(b -> pick(rule, today, b.docId(), b.docNo(), b.dueDate(), b.openAmount(), due));
            } else {
                customers.compute(rule.partyId(), today, null, 0, MAX_BILLS).invoices()
                        .forEach(b -> pick(rule, today, b.docId(), b.docNo(), b.dueDate(), b.openAmount(), due));
            }
            if (!due.isEmpty()) {
                sent += reminders.deliver(rule.partyId(), due);
            }
        }
        return sent;
    }

    /** The smallest rule day that is not before the days left; for a late bill, the latest repeat reached (-7, -14, ...). */
    private static void pick(Rule rule, LocalDate today, java.util.UUID docId, String docNo, LocalDate dueDate,
            String open, List<DueBill> out) {
        long left = ChronoUnit.DAYS.between(today, dueDate);
        if (left < 0) {
            // Already late: the k-th repeat after the due date, if the rule repeats. The latest one reached is the one to send.
            Integer every = rule.overdueEveryDays();
            long late = -left;
            if (every != null && late >= every) {
                out.add(new DueBill(docId, docNo, dueDate, open, (int) -(late / every * every)));
            }
            return;
        }
        rule.daysBefore().stream().sorted().filter(d -> d >= left).findFirst()
                .ifPresent(d -> out.add(new DueBill(docId, docNo, dueDate, open, d)));
    }
}
