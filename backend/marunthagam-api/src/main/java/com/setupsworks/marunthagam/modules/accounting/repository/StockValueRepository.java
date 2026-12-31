package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * What the stock was worth on a day, by the business's valuation method. It comes from the database function
 * {@code stock_unit_cost} that the inventory reports read too, so the books and the stock reports agree; a batch with no
 * cost counts as 0.
 */
public interface StockValueRepository extends Repository<Voucher, UUID> {

    interface ItemStock {

        UUID getBranchId();

        UUID getItemId();

        String getItemName();

        BigDecimal getQty();

        BigDecimal getValue();
    }

    /** Stock on hand of every branch before {@code end}. */
    @Query(nativeQuery = true, value = """
            select coalesce(sum(qty * cost), 0) from (
                select sum(m.qty_change) as qty, coalesce(uc.unit_cost, 0) as cost
                  from inventory_movement m join stock_unit_cost(:tenantId, :end) uc on uc.batch_id = m.batch_id
                 where m.tenant_id = :tenantId and m.occurred_at < :end
                 group by m.batch_id, uc.unit_cost
                having sum(m.qty_change) > 0) s""")
    BigDecimal valueBefore(@Param("tenantId") UUID tenantId, @Param("end") Instant end);

    /** The same per branch of a company and item. */
    @Query(nativeQuery = true, value = """
            select m.branch_id as "branchId", b.item_id as "itemId", i.name as "itemName", sum(m.qty_change) as qty,
                   sum(m.qty_change * coalesce(uc.unit_cost, 0)) as value
              from inventory_movement m
              join batch b on b.id = m.batch_id and b.tenant_id = m.tenant_id and b.branch_id = m.branch_id
              join stock_unit_cost(:tenantId, :end) uc on uc.batch_id = m.batch_id
              join item i on i.id = b.item_id and i.tenant_id = b.tenant_id
              join branch br on br.id = m.branch_id and br.tenant_id = m.tenant_id
             where m.tenant_id = :tenantId and br.company_id = :companyId and m.occurred_at < :end
             group by m.branch_id, b.item_id, i.name
            having sum(m.qty_change) > 0
             order by i.name""")
    List<ItemStock> findItemsBefore(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId,
            @Param("end") Instant end);
}
