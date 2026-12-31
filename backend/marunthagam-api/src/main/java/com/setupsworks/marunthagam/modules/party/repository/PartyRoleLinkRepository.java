package com.setupsworks.marunthagam.modules.party.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.domain.PartyRoleLink;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Links between a supplier and a customer, with both. Every query names the tenant. */
public interface PartyRoleLinkRepository extends JpaRepository<PartyRoleLink, UUID> {

    /** The link a party is in, as supplier or as customer. */
    @Query("""
            select l from PartyRoleLink l join fetch l.supplier s join fetch l.customer c
             where l.tenantId = :tenantId and (s.id = :partyId or c.id = :partyId)""")
    Optional<PartyRoleLink> findOfParty(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    @Query("""
            select l from PartyRoleLink l join fetch l.supplier join fetch l.customer
             where l.tenantId = :tenantId and l.id = :id""")
    Optional<PartyRoleLink> findOne(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
