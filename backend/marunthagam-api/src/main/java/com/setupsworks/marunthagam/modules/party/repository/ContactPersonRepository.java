package com.setupsworks.marunthagam.modules.party.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.domain.ContactPerson;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** A party's contacts. Every query names the tenant. */
public interface ContactPersonRepository extends JpaRepository<ContactPerson, UUID> {

    long countByTenantIdAndPartyId(UUID tenantId, UUID partyId);

    @Query("select c from ContactPerson c where c.tenantId = :tenantId and c.partyId = :partyId and c.type = 'PRIMARY'")
    Optional<ContactPerson> findPrimary(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    /** The primary contact first, then in the order they were added (UUIDv7 ids are time-ordered). */
    @Query("""
            select c from ContactPerson c where c.tenantId = :tenantId and c.partyId = :partyId
             order by case when c.type = 'PRIMARY' then 0 else 1 end, c.id""")
    List<ContactPerson> findOfParty(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);
}
