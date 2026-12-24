package com.setupsworks.marunthagam.modules.party.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Payment reminders of suppliers and customers (PTY-21). party owns the rules and the record of what was sent; reporting
 * knows which bills are open and when they fall due, so it asks for the rules and hands back the bills that qualify.
 * Both work on the current tenant ({@code TenantContext}).
 */
public interface PaymentReminders {

    /** {@code daysBefore} are days before the due date (0 = on the day); empty while the feature is off. */
    record Rule(UUID partyId, String partyType, String name, List<Integer> daysBefore, Integer overdueEveryDays) {
    }

    /** {@code daysBefore} is the rule day it matches; a negative number is an overdue reminder (-7: seven days late). */
    record DueBill(UUID docId, String docNo, LocalDate dueDate, String openAmount, int daysBefore) {
    }

    /** Businesses that have at least one rule; read as the system by the daily job. */
    List<UUID> tenantsWithRules();

    List<Rule> enabledRules();

    /** Sends what was not already sent for these bills; returns how many reminders went out. */
    int deliver(UUID partyId, List<DueBill> bills);
}
