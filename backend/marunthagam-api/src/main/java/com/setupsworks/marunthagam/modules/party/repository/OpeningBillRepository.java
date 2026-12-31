package com.setupsworks.marunthagam.modules.party.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.domain.OpeningBill;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Outstanding bills brought in at the start. Every query names the tenant. */
public interface OpeningBillRepository extends JpaRepository<OpeningBill, UUID> {

    interface OverdueBill {

        UUID getBillId();

        UUID getPartyId();

        String getPartyName();

        String getBillNo();

        LocalDate getDueDate();

        BigDecimal getAmount();
    }

    /** Bills active customers and retailers still owe us (side DR) that fell due on or before {@code due}. */
    @Query("""
            select b.id as billId, p.id as partyId, p.name as partyName, b.billNo as billNo, b.dueDate as dueDate,
                   b.amount as amount
              from OpeningBill b join Party p on p.id = b.partyId and p.tenantId = b.tenantId
             where b.tenantId = :tenantId and b.side = 'DR' and p.active = true and p.type in :types
               and b.dueDate <= :due
             order by b.dueDate, b.id""")
    List<OverdueBill> findOverdue(@Param("tenantId") UUID tenantId, @Param("types") Collection<PartyType> types,
            @Param("due") LocalDate due);

    boolean existsByTenantIdAndPartyId(UUID tenantId, UUID partyId);

    @Query("""
            select count(b) > 0 from OpeningBill b
             where b.tenantId = :tenantId and b.partyId = :partyId and lower(b.billNo) = lower(:billNo)""")
    boolean billExists(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId, @Param("billNo") String billNo);

    @Query("""
            select b from OpeningBill b where b.tenantId = :tenantId and b.partyId = :partyId
             order by b.dueDate, lower(b.billNo)""")
    List<OpeningBill> findOfParty(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);
}
