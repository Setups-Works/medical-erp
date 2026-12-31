package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.HeldBill;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBillStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HeldBillRepository extends JpaRepository<HeldBill, UUID> {

    /** {@code pattern}: "%" finds all; an "any" flag switches its filter off, and the value beside it is then not looked at. */
    record Filter(Collection<HeldBillStatus> states, boolean anyBranch, UUID branchId, boolean anyHolder, UUID heldBy, String pattern) {
    }

    interface Counts {

        long getOpen();

        long getDiscarded();
    }

    /** Newest first; ties by id, so pages never overlap. */
    @EntityGraph(attributePaths = "branch")
    @Query("""
            select b from HeldBill b
             where b.tenantId = :tenantId and b.status in :#{#f.states()}
               and (:#{#f.anyBranch()} = true or b.branch.id = :#{#f.branchId()})
               and (:#{#f.anyHolder()} = true or b.heldBy = :#{#f.heldBy()})
               and (lower(coalesce(b.label, '')) like :#{#f.pattern()} escape '!'
                    or lower(coalesce(b.customerName, '')) like :#{#f.pattern()} escape '!'
                    or exists (select 1 from HeldBillLine l where l.bill = b and lower(l.itemName) like :#{#f.pattern()} escape '!'))
             order by b.heldAt desc, b.id desc""")
    Page<HeldBill> search(@Param("tenantId") UUID tenantId, @Param("f") Filter f, Pageable at);

    /** Within the branch and person of the filter only: its states and text are not looked at. */
    @Query("""
            select count(b) filter (where b.status = HELD) as open, count(b) filter (where b.status = DISCARDED) as discarded
              from HeldBill b
             where b.tenantId = :tenantId and (:#{#f.anyBranch()} = true or b.branch.id = :#{#f.branchId()})
               and (:#{#f.anyHolder()} = true or b.heldBy = :#{#f.heldBy()})""")
    Counts countStates(@Param("tenantId") UUID tenantId, @Param("f") Filter f);

    Optional<HeldBill> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Holds the bill until the transaction ends, so two people can't discard it at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from HeldBill b where b.tenantId = :tenantId and b.id = :id")
    Optional<HeldBill> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** A retried hold: the bill this person already made with this key. */
    Optional<HeldBill> findByTenantIdAndHeldByAndIdempotencyKey(UUID tenantId, UUID heldBy, UUID idempotencyKey);

    long countByTenantIdAndBranch_IdAndStatus(UUID tenantId, UUID branchId, HeldBillStatus status);

    /** Lets one request with this key at a time go on, until its transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    int lockKey(@Param("key") String key);
}
