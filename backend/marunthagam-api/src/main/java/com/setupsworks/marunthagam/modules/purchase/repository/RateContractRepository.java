package com.setupsworks.marunthagam.modules.purchase.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.RateContract;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Distributor rate contracts. Every query names the tenant; row-level security is the safety net behind it. */
public interface RateContractRepository extends JpaRepository<RateContract, UUID> {

    @Query("""
            select c from RateContract c join fetch c.item i
             where c.tenantId = :tenantId and c.supplierId = :supplierId order by i.name, c.validFrom desc, c.id""")
    List<RateContract> findForSupplier(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            Limit limit);

    /** The contracts of these medicines that cover {@code on}, newest start first. */
    @Query("""
            select c from RateContract c join fetch c.item
             where c.tenantId = :tenantId and c.supplierId = :supplierId and c.item.id in :itemIds
               and c.validFrom <= :on and (c.validTo is null or c.validTo >= :on)
             order by c.validFrom desc, c.id""")
    List<RateContract> findValid(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            @Param("itemIds") Collection<UUID> itemIds, @Param("on") LocalDate on);

    /** The same with every active supplier. */
    @Query("""
            select c from RateContract c join fetch c.item
              join PurchaseSupplier p on p.id = c.supplierId and p.tenantId = c.tenantId and p.active = true
             where c.tenantId = :tenantId and c.item.id in :itemIds
               and c.validFrom <= :on and (c.validTo is null or c.validTo >= :on)
             order by c.validFrom desc, c.id""")
    List<RateContract> findValidWithAnyone(@Param("tenantId") UUID tenantId, @Param("itemIds") Collection<UUID> itemIds,
            @Param("on") LocalDate on);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from RateContract c where c.tenantId = :tenantId and c.id = :id")
    Optional<RateContract> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** One save at a time per supplier and medicine, so two can't both pass the overlap check. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    @Query("""
            select count(c) > 0 from RateContract c
             where c.tenantId = :tenantId and c.supplierId = :supplierId and c.item.id = :itemId
               and c.id <> :exceptId
               and c.validFrom <= :to and (c.validTo is null or c.validTo >= :from)""")
    boolean overlaps(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            @Param("itemId") UUID itemId, @Param("exceptId") UUID exceptId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
