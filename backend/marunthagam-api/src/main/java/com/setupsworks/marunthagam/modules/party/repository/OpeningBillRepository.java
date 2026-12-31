package com.setupsworks.marunthagam.modules.party.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.domain.OpeningBill;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Outstanding bills brought in at the start. Every query names the tenant. */
public interface OpeningBillRepository extends JpaRepository<OpeningBill, UUID> {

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
