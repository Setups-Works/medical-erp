package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.ReturnParty;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** A link to the supplier or customer; the party facade has already said that it exists. */
public interface ReturnPartyRepository extends Repository<ReturnParty, UUID> {

    ReturnParty getReferenceById(UUID id);

    /** Someone goods are sold to; a supplier or doctor is not. */
    @Query("""
            select count(p) > 0 from ReturnParty p
             where p.tenantId = :tenantId and p.id = :id and p.partyType in ('CUSTOMER', 'RETAILER')""")
    boolean existsCustomer(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
