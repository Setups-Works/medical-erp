package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.DamagedStockBalance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DamagedStockBalanceRepository extends JpaRepository<DamagedStockBalance, UUID> {

    @Query("select b.batchId as batchId, b.qty as qty from DamagedStockBalance b where b.tenantId = :tenantId and b.batchId in :batchIds and b.qty > 0")
    List<OnHand> findOnHand(@Param("tenantId") UUID tenantId, @Param("batchIds") Collection<UUID> batchIds);

    interface OnHand {

        UUID getBatchId();

        BigDecimal getQty();
    }

    /** Creates the balance with the quantity, or adds it: one statement, so two documents at once both count. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            insert into damaged_stock_balance as d (batch_id, tenant_id, branch_id, qty, updated_at)
            values (:batchId, :tenantId, :branchId, :change, :now)
            on conflict (batch_id) do update set qty = d.qty + excluded.qty, updated_at = excluded.updated_at""")
    int add(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, @Param("batchId") UUID batchId,
            @Param("change") BigDecimal change, @Param("now") Instant now);

    /** 0 when there isn't that much. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update damaged_stock_balance set qty = qty - :qty, updated_at = :now
             where tenant_id = :tenantId and branch_id = :branchId and batch_id = :batchId and qty >= :qty""")
    int take(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, @Param("batchId") UUID batchId,
            @Param("qty") BigDecimal qty, @Param("now") Instant now);
}
