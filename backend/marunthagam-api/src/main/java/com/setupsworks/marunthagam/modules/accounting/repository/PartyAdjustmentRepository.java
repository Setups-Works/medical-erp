package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.PartyAdjustment;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PartyAdjustmentRepository extends JpaRepository<PartyAdjustment, UUID> {

    /** The names a document is shown with, as they are now. */
    interface Names {

        UUID getId();

        String getBranchName();

        String getCustomerName();

        /** Null on an interest note. */
        String getSupplierName();
    }

    Optional<PartyAdjustment> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from PartyAdjustment a where a.tenantId = :tenantId and a.id = :id")
    Optional<PartyAdjustment> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    Optional<PartyAdjustment> findByTenantIdAndCreatedByAndIdempotencyKey(UUID tenantId, UUID createdBy, String key);

    /** Newest first. {@code kinds}: those wanted. */
    @Query("""
            select a from PartyAdjustment a where a.tenantId = :tenantId and a.kind in :kinds
             order by a.docDate desc, a.id desc""")
    List<PartyAdjustment> findLatest(@Param("tenantId") UUID tenantId, @Param("kinds") Collection<String> kinds,
            Limit limit);

    @Query("""
            select a from PartyAdjustment a
             where a.tenantId = :tenantId and a.kind in :kinds and a.customerId = :customerId
             order by a.docDate desc, a.id desc""")
    List<PartyAdjustment> findLatestOf(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId,
            @Param("kinds") Collection<String> kinds, Limit limit);

    @Query(nativeQuery = true, value = """
            select a.id, b.name as "branchName", c.name as "customerName", s.name as "supplierName"
              from party_adjustment a
              join branch b on b.id = a.branch_id and b.tenant_id = a.tenant_id
              join party c on c.id = a.customer_id and c.tenant_id = a.tenant_id
              left join party s on s.id = a.supplier_id and s.tenant_id = a.tenant_id
             where a.tenant_id = :tenantId and a.id in (:ids)""")
    List<Names> findNames(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** What posted (not reversed) documents of a kind already took from a customer's balance; null when nothing. */
    @Query("""
            select sum(a.amount) from PartyAdjustment a
             where a.tenantId = :tenantId and a.customerId = :customerId and a.kind = :kind and a.status = 'POSTED'""")
    BigDecimal sumPosted(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId,
            @Param("kind") String kind);

    /** Posted documents made out to the customers, oldest first. */
    @Query("""
            select a from PartyAdjustment a
             where a.tenantId = :tenantId and a.status = 'POSTED' and a.customerId in :customerIds
             order by a.docDate, a.id""")
    List<PartyAdjustment> findPostedOfCustomers(@Param("tenantId") UUID tenantId,
            @Param("customerIds") Collection<UUID> customerIds);

    /** Posted contra vouchers with the supplier, oldest first. */
    @Query("""
            select a from PartyAdjustment a
             where a.tenantId = :tenantId and a.status = 'POSTED' and a.supplierId = :supplierId
             order by a.docDate, a.id""")
    List<PartyAdjustment> findPostedOfSupplier(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId);
}
