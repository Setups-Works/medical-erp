package com.setupsworks.marunthagam.modules.sales.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.Quotation;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QuotationRepository extends JpaRepository<Quotation, UUID> {

    /** {@code pattern}: "%" finds all; {@code states}: OPEN, EXPIRED (open past its date), CONVERTED, CANCELLED. */
    @EntityGraph(attributePaths = "branch")
    @Query("""
            select q from Quotation q where q.tenantId = :tenantId and q.branch.id in :branchIds
               and (lower(q.docNo) like :pattern escape '!' or lower(coalesce(q.customerName, '')) like :pattern escape '!')
               and (case when q.status = CONVERTED then 'CONVERTED' when q.status = CANCELLED then 'CANCELLED'
                         when q.validUntil < :today then 'EXPIRED' else 'OPEN' end) in :states
             order by q.docDate desc, q.docNo desc, q.id""")
    Page<Quotation> search(@Param("tenantId") UUID tenantId, @Param("branchIds") Collection<UUID> branchIds,
            @Param("pattern") String pattern, @Param("states") Collection<String> states, @Param("today") LocalDate today,
            Pageable at);

    Optional<Quotation> findByTenantIdAndId(UUID tenantId, UUID id);

    /** The quotation an Idempotency-Key already made. */
    Optional<Quotation> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID idempotencyKey);

    /** Lets one request with this key at a time go on, until its transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    int lockKey(@Param("key") String key);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from Quotation q where q.tenantId = :tenantId and q.id = :id")
    Optional<Quotation> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
