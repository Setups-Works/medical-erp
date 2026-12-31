package com.setupsworks.marunthagam.modules.party.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.domain.PartyAddress;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** A party's addresses. Every query names the tenant. */
public interface PartyAddressRepository extends JpaRepository<PartyAddress, UUID> {

    interface PartyCity {
        UUID getPartyId();

        String getCity();
    }

    long countByTenantIdAndPartyId(UUID tenantId, UUID partyId);

    @Query("select a from PartyAddress a where a.tenantId = :tenantId and a.partyId = :partyId and a.type = 'BILLING'")
    Optional<PartyAddress> findBilling(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    /** The billing address first, then in the order they were added. */
    @Query("""
            select a from PartyAddress a where a.tenantId = :tenantId and a.partyId = :partyId
             order by case when a.type = 'BILLING' then 0 else 1 end, a.id""")
    List<PartyAddress> findOfParty(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    @Query("""
            select a.partyId as partyId, a.city as city from PartyAddress a
             where a.tenantId = :tenantId and a.partyId in :partyIds and a.type = 'BILLING'""")
    List<PartyCity> billingCities(@Param("tenantId") UUID tenantId, @Param("partyIds") Collection<UUID> partyIds);

    /** The first recorded address of every party (UUIDv7 ids are time-ordered). */
    @Query("""
            select a.partyId as partyId, trim(a.city) as city from PartyAddress a
             where a.tenantId = :tenantId
               and not exists (select 1 from PartyAddress b
                                where b.tenantId = a.tenantId and b.partyId = a.partyId and b.id < a.id)
             order by a.partyId""")
    List<PartyCity> firstCities(@Param("tenantId") UUID tenantId);
}
