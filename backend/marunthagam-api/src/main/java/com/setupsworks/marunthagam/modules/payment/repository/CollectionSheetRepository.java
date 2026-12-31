package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.CollectionSheet;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CollectionSheetRepository
        extends JpaRepository<CollectionSheet, UUID>, JpaSpecificationExecutor<CollectionSheet> {

    interface SalesmanBills {

        UUID getSalesmanId();

        long getSheets();

        long getBills();

        /** Null when none of the sheets has a bill. */
        BigDecimal getAssigned();
    }

    /** One transaction at a time per key, until it ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    Optional<CollectionSheet> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<CollectionSheet> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from CollectionSheet s where s.tenantId = :tenantId and s.id = :id")
    Optional<CollectionSheet> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** What each salesman was given on sheets dated in the range; cancelled sheets are left out. */
    @Query("""
            select s.salesmanId as salesmanId, count(distinct s.id) as sheets, count(l.id) as bills,
                   sum(l.assigned) as assigned
              from CollectionSheet s left join CollectionSheetLine l on l.sheetId = s.id and l.tenantId = s.tenantId
             where s.tenantId = :tenantId and s.status <> 'CANCELLED' and s.sheetDate between :from and :to
             group by s.salesmanId""")
    List<SalesmanBills> sumBySalesman(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
