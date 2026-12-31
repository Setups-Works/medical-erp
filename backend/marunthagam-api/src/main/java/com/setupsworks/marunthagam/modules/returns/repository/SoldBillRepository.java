package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SoldBill;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads the posted sales invoices a rate note can be raised against; nothing is written here. */
public interface SoldBillRepository extends Repository<SoldBill, UUID> {

    /** Newest first; {@code contains} is a pattern of {@link SearchText} for the number and the name, "%" for all. */
    @Query("""
            select i from SoldBill i left join fetch i.party p
             where i.tenantId = :tenantId and i.status = 'POSTED' and i.branchId in :branchIds
               and (lower(i.docNo) like :contains escape '!' or lower(coalesce(i.customerName, p.name, '')) like :contains escape '!')
             order by i.docDate desc, i.docNo desc""")
    List<SoldBill> findPosted(@Param("tenantId") UUID tenantId, @Param("branchIds") Collection<UUID> branchIds,
            @Param("contains") String contains, Limit limit);

    @Query("""
            select i from SoldBill i left join fetch i.party
             where i.tenantId = :tenantId and i.id = :id and i.status = 'POSTED' and i.branchId in :branchIds""")
    Optional<SoldBill> findPosted(@Param("tenantId") UUID tenantId, @Param("branchIds") Collection<UUID> branchIds,
            @Param("id") UUID id);

    /** As {@link #findPosted}, the latest made first on the same day. */
    @Query("""
            select i from SoldBill i left join fetch i.party p
             where i.tenantId = :tenantId and i.status = 'POSTED' and i.branchId in :branchIds
               and (lower(i.docNo) like :contains escape '!' or lower(coalesce(i.customerName, p.name, '')) like :contains escape '!')
             order by i.docDate desc, i.id desc""")
    List<SoldBill> findLatest(@Param("tenantId") UUID tenantId, @Param("branchIds") Collection<UUID> branchIds,
            @Param("contains") String contains, Limit limit);

    /**
     * Holds the invoice until the transaction ends and says its status: two returns of one invoice are checked one after
     * the other, so together they never take back more than was sold, and it can't be cancelled while one is posted.
     */
    @Query(nativeQuery = true, value = "select status from sales_invoice where tenant_id = :tenantId and id = :id for update")
    Optional<String> lock(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Points at the invoice without reading it. */
    SoldBill getReferenceById(UUID id);
}
