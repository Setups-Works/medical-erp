package com.setupsworks.marunthagam.modules.party.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PaymentReminderRule;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Payment reminder rules and the reminders already sent (PTY-21). */
public interface PaymentReminderRuleRepository extends JpaRepository<PaymentReminderRule, UUID> {

    interface RuleOfParty {
        PaymentReminderRule getRule();

        Party getParty();
    }

    Optional<PaymentReminderRule> findByTenantIdAndPartyId(UUID tenantId, UUID partyId);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PaymentReminderRule r where r.tenantId = :tenantId and r.partyId = :partyId")
    Optional<PaymentReminderRule> findForUpdate(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    /** Rules of parties still in use (active, not merged away), also those that only record a consent. */
    @Query("""
            select r as rule, p as party from PaymentReminderRule r
              join Party p on p.id = r.partyId and p.tenantId = r.tenantId
             where r.tenantId = :tenantId and p.mergedIntoId is null and p.active = true
             order by lower(p.name), p.id""")
    List<RuleOfParty> findInUse(@Param("tenantId") UUID tenantId);

    /** Across businesses: the caller runs as the system. */
    @Query("select distinct r.tenantId from PaymentReminderRule r")
    List<UUID> tenantsWithRules();

    /** 1 the first time a reminder is claimed for this bill, due date and day; 0 when it was sent before. */
    @Modifying
    @Query(value = """
            insert into party_reminder_sent (tenant_id, party_id, doc_id, due_date, days_before, sent_at)
            values (:tenantId, :partyId, :docId, :dueDate, :daysBefore, :now) on conflict do nothing""",
            nativeQuery = true)
    int claim(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId, @Param("docId") UUID docId,
            @Param("dueDate") LocalDate dueDate, @Param("daysBefore") int daysBefore, @Param("now") Instant now);
}
