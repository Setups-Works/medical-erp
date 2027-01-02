package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.StockRequest;
import com.setupsworks.marunthagam.modules.purchase.domain.StockRequestStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Customers' stock requests. */
public interface StockRequestRepository extends JpaRepository<StockRequest, UUID> {

    interface RequestRow {

        UUID getId();

        UUID getBranchId();

        String getBranchName();

        UUID getCustomerId();

        String getCustomerName();

        UUID getItemId();

        String getItemName();

        BigDecimal getQty();

        String getNote();

        String getStatus();

        boolean getShortBookFed();

        Instant getNotifiedAt();

        String getNotifyChannel();

        String getNotifyStatus();

        Instant getClosedAt();

        String getCloseReason();

        Instant getCreatedAt();

        long getVersion();
    }

    interface StatusCount {

        StockRequestStatus getStatus();

        long getRequests();
    }

    String COLUMNS = """
            select r.id as "id", r.branch_id as "branchId", b.name as "branchName", r.customer_id as "customerId",
                   p.name as "customerName", r.item_id as "itemId", r.item_name as "itemName", r.qty as "qty",
                   r.note as "note", r.status as "status", r.short_book_fed as "shortBookFed",
                   r.notified_at as "notifiedAt", r.notify_channel as "notifyChannel",
                   r.notify_status as "notifyStatus", r.closed_at as "closedAt", r.close_reason as "closeReason",
                   r.created_at as "createdAt", r.version as "version"
            """;
    String FROM = """
              from stock_request r
              join branch b on b.id = r.branch_id and b.tenant_id = r.tenant_id
              join party p on p.id = r.customer_id and p.tenant_id = r.tenant_id
            """;
    String FILTER = """
             where r.tenant_id = :#{#f.tenantId()} and r.branch_id in (:#{#f.branches()})
               and (:#{#f.anyStatus()} = true or r.status = :#{#f.status()})
               and (:#{#f.anyBranch()} = true or r.branch_id = :#{#f.branchId()})
               and (lower(r.item_name) like :#{#f.pattern()} escape '!' or lower(p.name) like :#{#f.pattern()} escape '!')
            """;

    /** Those to call first, then the waiting ones, then the closed ones; the newest first in each. */
    @Query(nativeQuery = true, value = COLUMNS + FROM + FILTER + """
             order by case r.status when 'NOTIFIED' then 0 when 'OPEN' then 1 else 2 end, r.created_at desc, r.id desc
             offset :offset limit :size""")
    List<RequestRow> findRows(@Param("f") StockRequestFilter filter, @Param("offset") long offset,
            @Param("size") int size);

    @Query(nativeQuery = true, value = "select count(*)" + FROM + FILTER)
    long countRows(@Param("f") StockRequestFilter filter);

    @Query(nativeQuery = true, value = COLUMNS + FROM + " where r.tenant_id = :tenantId and r.id = :id")
    Optional<RequestRow> findRow(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Every waiting request of the business, oldest first. */
    @Query(nativeQuery = true, value = COLUMNS + FROM
            + " where r.tenant_id = :tenantId and r.status = 'OPEN' order by r.created_at, r.id")
    List<RequestRow> findWaiting(@Param("tenantId") UUID tenantId);

    @Query("""
            select r.status as status, count(r) as requests from StockRequest r
             where r.tenantId = :tenantId and r.branchId in :branches group by r.status""")
    List<StatusCount> countByStatus(@Param("tenantId") UUID tenantId, @Param("branches") Collection<UUID> branches);

    /** Locks the row until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from StockRequest r where r.tenantId = :tenantId and r.id = :id")
    Optional<StockRequest> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    boolean existsByTenantIdAndBranchIdAndCustomerIdAndItemIdAndStatus(UUID tenantId, UUID branchId, UUID customerId,
            UUID itemId, StockRequestStatus status);

    /** One transaction at a time per key, until it ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    /** Which way the message went. Not a change by a person, so the version stays. */
    @Modifying
    @Query("""
            update StockRequest r set r.notifyChannel = :channel, r.notifyStatus = :status
             where r.tenantId = :tenantId and r.id = :id""")
    void recordDelivery(@Param("tenantId") UUID tenantId, @Param("id") UUID id, @Param("channel") String channel,
            @Param("status") String status);

    /** The businesses with a waiting request. Run as the system: it looks across businesses. */
    @Query(nativeQuery = true, value = "select distinct tenant_id from stock_request where status = 'OPEN'")
    List<UUID> findTenantsWaiting();
}
