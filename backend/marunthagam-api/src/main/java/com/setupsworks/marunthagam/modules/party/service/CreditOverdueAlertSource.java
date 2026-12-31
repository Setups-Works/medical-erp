package com.setupsworks.marunthagam.modules.party.service;

import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Notice;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Severity;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.OpeningBillRepository;
import com.setupsworks.marunthagam.modules.party.repository.OpeningBillRepository.OverdueBill;

import org.springframework.stereotype.Service;

/**
 * CREDIT_OVERDUE (NTF-05): a bill a customer or retailer owes us (side DR) that is overdue by at least the business's
 * number of days (due date + days is today or earlier). Raised again each ISO week while it is still on the books.
 * <p>
 * Today the only bills are the opening bills brought in by import (PLT-26); there are no receipts or allocations yet,
 * so nothing settles them. Credit-sale invoices and their payments do not exist (sales posting is P6), so they are not
 * watched: they join here, through the outstanding they will expose, once receipts exist. Tells the people who may see
 * what is outstanding.
 */
@Service
class CreditOverdueAlertSource implements AlertSource {

    static final String CODE = "CREDIT_OVERDUE";
    static final String RECIPIENT_PERMISSION = "party.outstanding.view";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private static final Set<PartyType> CUSTOMERS = Set.of(PartyType.CUSTOMER, PartyType.RETAILER);

    private final OpeningBillRepository bills;
    private final AlertRecipients recipients;

    CreditOverdueAlertSource(OpeningBillRepository bills, AlertRecipients recipients) {
        this.bills = bills;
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
        List<OverdueBill> overdue = bills.findOverdue(tenantId, CUSTOMERS, today.minusDays(threshold));
        if (overdue.isEmpty()) {
            return List.of();
        }
        List<UUID> people = recipients.holdersOf(tenantId, RECIPIENT_PERMISSION);
        String week = AlertSource.week(today);
        return overdue.stream().map(b -> {
            long late = ChronoUnit.DAYS.between(b.getDueDate(), today);
            String amount = b.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString();
            return new Finding(b.getBillId() + ":" + week, people,
                    new Notice(CODE, Severity.WARNING, AlertSource.cut("Credit overdue: " + b.getPartyName(), 120),
                            AlertSource.cut("Bill " + b.getBillNo() + " of Rs " + amount + " was due on "
                                    + DATE.format(b.getDueDate()) + " (" + late + (late == 1 ? " day" : " days")
                                    + " overdue).", 500),
                            "/masters/customers/detail?id=" + b.getPartyId()));
        }).toList();
    }
}
