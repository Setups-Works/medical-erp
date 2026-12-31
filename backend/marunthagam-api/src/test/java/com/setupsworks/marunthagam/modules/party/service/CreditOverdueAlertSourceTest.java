package com.setupsworks.marunthagam.modules.party.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource.Finding;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.OpeningBillRepository;
import com.setupsworks.marunthagam.modules.party.repository.OpeningBillRepository.OverdueBill;

import org.junit.jupiter.api.Test;

/** Decision rules of the credit-overdue alert (NTF-05). */
class CreditOverdueAlertSourceTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);

    private static final Set<PartyType> CUSTOMERS = Set.of(PartyType.CUSTOMER, PartyType.RETAILER);

    private record Bill(UUID getBillId, UUID getPartyId, String getPartyName, String getBillNo, LocalDate getDueDate,
            BigDecimal getAmount) implements OverdueBill {
    }

    private final OpeningBillRepository store = mock(OpeningBillRepository.class);
    private final AlertRecipients recipients = mock(AlertRecipients.class);

    @Test
    void asksForBillsDueThresholdDaysAgoOrEarlierAndWordsTheNotice() {
        UUID bill = UUID.randomUUID();
        UUID party = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        when(store.findOverdue(TENANT, CUSTOMERS, TODAY.minusDays(7))).thenReturn(List.of(new Bill(bill,
                party, "Sri Medicals", "INV-9", TODAY.minusDays(10), new BigDecimal("1250.5000"))));
        when(recipients.holdersOf(TENANT, "party.outstanding.view")).thenReturn(List.of(person));

        List<Finding> found = new CreditOverdueAlertSource(store, recipients).scan(TENANT, 7, TODAY, Instant.now());

        assertThat(found).hasSize(1);
        Finding f = found.getFirst();
        assertThat(f.key()).isEqualTo(bill + ":2026-W51");
        assertThat(f.recipients()).containsExactly(person);
        assertThat(f.notice().kind()).isEqualTo("CREDIT_OVERDUE");
        assertThat(f.notice().body()).contains("INV-9", "Rs 1250.50", "08-12-2026", "10 days overdue");
        assertThat(f.notice().link()).isEqualTo("/masters/customers/detail?id=" + party);
    }

    @Test
    void oneDayLateIsSingular() {
        when(store.findOverdue(TENANT, CUSTOMERS, TODAY.minusDays(1))).thenReturn(List.of(new Bill(
                UUID.randomUUID(), UUID.randomUUID(), "A", "B1", TODAY.minusDays(1), BigDecimal.TEN)));
        assertThat(new CreditOverdueAlertSource(store, recipients).scan(TENANT, 1, TODAY, Instant.now()).getFirst()
                .notice().body()).contains("1 day overdue");
    }

    @Test
    void withoutANumberNothingIsRaised() {
        assertThat(new CreditOverdueAlertSource(store, recipients).scan(TENANT, null, TODAY, Instant.now())).isEmpty();
    }
}
