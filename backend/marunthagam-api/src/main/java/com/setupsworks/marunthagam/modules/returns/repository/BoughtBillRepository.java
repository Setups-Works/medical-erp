package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.BoughtBill;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads the posted purchase invoices a rate note can be raised against; nothing is written here. */
public interface BoughtBillRepository extends Repository<BoughtBill, UUID> {

    /** Newest first; {@code contains} is a pattern of {@link SearchText} for the number and the name, "%" for all. */
    @Query("""
            select i from BoughtBill i left join fetch i.party p
             where i.tenantId = :tenantId and i.status = 'POSTED' and i.branchId in :branchIds
               and (lower(i.docNo) like :contains escape '!' or lower(coalesce(p.name, '')) like :contains escape '!')
             order by i.docDate desc, i.docNo desc""")
    List<BoughtBill> findPosted(@Param("tenantId") UUID tenantId, @Param("branchIds") Collection<UUID> branchIds,
            @Param("contains") String contains, Limit limit);

    @Query("""
            select i from BoughtBill i left join fetch i.party
             where i.tenantId = :tenantId and i.id = :id and i.status = 'POSTED' and i.branchId in :branchIds""")
    Optional<BoughtBill> findPosted(@Param("tenantId") UUID tenantId, @Param("branchIds") Collection<UUID> branchIds,
            @Param("id") UUID id);
}
