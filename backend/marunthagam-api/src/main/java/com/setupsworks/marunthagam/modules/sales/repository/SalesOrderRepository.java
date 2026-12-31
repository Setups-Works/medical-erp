package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesOrder;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, UUID> {

    /** {@code pattern}: "%" finds all; an "any" flag switches its filter off, and the value beside it is then not looked at. */
    record Filter(Collection<SalesOrderStatus> states, boolean anyCustomer, UUID customerId, boolean anyBranch, UUID branchId,
            String pattern, LocalDate from, LocalDate to, boolean anySource, Collection<String> sources) {
    }

    interface StatusCount {

        SalesOrderStatus getStatus();

        long getOrders();
    }

    /** Newest first; ties by creation then id, so pages never overlap. */
    @EntityGraph(attributePaths = { "branch", "customer" })
    @Query("""
            select o from SalesOrder o join o.customer p
             where o.tenantId = :tenantId and o.status in :#{#f.states()}
               and (:#{#f.anyCustomer()} = true or p.id = :#{#f.customerId()})
               and (:#{#f.anyBranch()} = true or o.branch.id = :#{#f.branchId()})
               and (lower(o.docNo) like :#{#f.pattern()} escape '!' or lower(p.name) like :#{#f.pattern()} escape '!')
               and o.docDate between :#{#f.from()} and :#{#f.to()}
               and (:#{#f.anySource()} = true or o.source in :#{#f.sources()})
             order by o.docDate desc, o.createdAt desc, o.id desc""")
    Page<SalesOrder> search(@Param("tenantId") UUID tenantId, @Param("f") Filter f, Pageable at);

    @EntityGraph(attributePaths = { "branch", "customer" })
    @Query("""
            select o from SalesOrder o where o.tenantId = :tenantId and o.customer.id = :customerId
             order by o.docDate desc, o.createdAt desc, o.id desc""")
    Page<SalesOrder> findOfCustomer(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId, Pageable at);

    Optional<SalesOrder> findByTenantIdAndId(UUID tenantId, UUID id);

    List<SalesOrder> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    /** The order an Idempotency-Key already made. */
    Optional<SalesOrder> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID idempotencyKey);

    /** Lets one request with this key at a time go on, until its transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    int lockKey(@Param("key") String key);

    /** Holds the order until the transaction ends, so two changes can't interleave. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from SalesOrder o where o.tenantId = :tenantId and o.id = :id")
    Optional<SalesOrder> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** The value of the customer's other confirmed orders: promised but not billed, so it counts against the limit. */
    @Query("""
            select coalesce(sum(o.subtotal), 0) from SalesOrder o
             where o.tenantId = :tenantId and o.customer.id = :customerId and o.status = CONFIRMED and o.id <> :exceptId""")
    BigDecimal sumConfirmed(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId,
            @Param("exceptId") UUID exceptId);

    @Query("select o.status as status, count(o) as orders from SalesOrder o where o.tenantId = :tenantId group by o.status")
    List<StatusCount> countByStatus(@Param("tenantId") UUID tenantId);
}
