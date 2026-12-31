package com.setupsworks.marunthagam.modules.compliance.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.ComplianceMedicine;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The stock ledger of restricted medicines. Read-only joins on other modules' tables (movements, batches, medicines,
 * branches, bills); this module never writes them.
 */
public interface ControlledStockRepository extends Repository<ComplianceMedicine, UUID> {

    interface Movement {
        LocalDate getDay();

        String getBranchName();

        String getItemName();

        String getSchedule();

        String getBatchNo();

        String getMovementType();

        String getDocNo();

        BigDecimal getQtyChange();

        BigDecimal getBalance();
    }

    /**
     * Movements from {@code from} up to, not including, {@code to}. The running balance is worked out over all history
     * first, so the first row carries the opening stock.
     */
    @Query(nativeQuery = true, value = """
            select cast(x.occurred_at at time zone cast(:zone as text) as date) as day, x.branch_name as branchName,
                   x.item_name as itemName, x.schedule as schedule, x.batch_no as batchNo,
                   x.movement_type as movementType, x.doc_no as docNo, x.qty_change as qtyChange, x.balance as balance
              from (
                select m.id, m.occurred_at, br.name as branch_name, i.name as item_name, i.schedule, b.batch_no,
                       m.movement_type, coalesce(s.doc_no, p.doc_no) as doc_no, m.qty_change,
                       sum(m.qty_change) over (partition by m.branch_id, i.id order by m.occurred_at, m.id) as balance
                  from inventory_movement m
                  join batch b on b.id = m.batch_id and b.tenant_id = m.tenant_id
                  join item i on i.id = b.item_id and i.tenant_id = m.tenant_id
                  join branch br on br.id = m.branch_id and br.tenant_id = m.tenant_id
                  left join sales_invoice s on s.id = m.source_id and s.tenant_id = m.tenant_id
                  left join purchase_invoice p on p.id = m.source_id and p.tenant_id = m.tenant_id
                 where m.tenant_id = :tenantId and i.schedule in (:schedules)) x
             where x.occurred_at >= cast(:from as timestamptz) and x.occurred_at < cast(:to as timestamptz)
             order by x.item_name, x.branch_name, x.occurred_at, x.id limit :limit""")
    List<Movement> movements(@Param("tenantId") UUID tenantId, @Param("schedules") Collection<String> schedules,
            @Param("from") Instant from, @Param("to") Instant to, @Param("zone") String zone, @Param("limit") int limit);
}
