package com.setupsworks.marunthagam.modules.compliance.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.StockDestruction;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The destruction register. Every query names the tenant; row-level security is the safety net behind it. */
public interface StockDestructionRepository
        extends JpaRepository<StockDestruction, UUID>, JpaSpecificationExecutor<StockDestruction> {

    /** What one record holds, for the list. */
    interface Total {
        UUID getId();

        long getLineCount();

        BigDecimal getTotalQty();
    }

    interface Destroyed {
        UUID getAdjustmentLineId();

        BigDecimal getQty();
    }

    Optional<StockDestruction> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<StockDestruction> findByTenantIdAndIdempotencyKey(UUID tenantId, String key);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from StockDestruction d where d.tenantId = :tenantId and d.id = :id")
    Optional<StockDestruction> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** One transaction at a time per key, until it ends: a repeated request waits and then finds the first record. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    /** Locks the write-off (inventory's table) so two records cannot both claim the last of its quantity. */
    @Query(nativeQuery = true, value = """
            select 1 from stock_adjustment where tenant_id = :tenantId and id = :id for update""")
    Integer lockAdjustment(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("""
            select l.destruction.id as id, count(l) as lineCount, sum(l.qty) as totalQty
              from StockDestructionLine l
             where l.tenantId = :tenantId and l.destruction.id in :ids group by l.destruction.id""")
    List<Total> totals(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** Quantity already destroyed per adjustment line, by POSTED records (a cancelled one gives its quantities back). */
    @Query("""
            select l.adjustmentLineId as adjustmentLineId, sum(l.qty) as qty
              from StockDestructionLine l join l.destruction d
             where l.tenantId = :tenantId and d.status = DestructionStatus.POSTED and d.adjustmentId in :adjustmentIds
             group by l.adjustmentLineId""")
    List<Destroyed> destroyedByLine(@Param("tenantId") UUID tenantId,
            @Param("adjustmentIds") Collection<UUID> adjustmentIds);
}
