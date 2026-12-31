package com.setupsworks.marunthagam.modules.taxation.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.RateChange;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * GST rate changes (GST-15) and what one would touch. Every query names the tenant. The impact reads the catalog, inventory
 * and purchase tables, the way the stock pages read names: figures only, nothing outside taxation is written.
 */
public interface RateChangeRepository extends JpaRepository<RateChange, UUID> {

    /** Of the medicines whose HSN begins with the code: how many, their stock at cost and the open purchase orders. */
    interface Impact {
        /** Null in the totals. */
        String getHsn();

        long getMedicines();

        long getBatches();

        BigDecimal getStockQty();

        BigDecimal getStockValue();

        long getOpenOrders();
    }

    interface Person {
        UUID getId();

        String getName();
    }

    Optional<RateChange> findByTenantIdAndId(UUID tenantId, UUID id);

    /** {@code digits}: a LIKE pattern of digits; a change matches when one of its codes does. */
    @Query("""
            select count(c) from RateChange c
             where c.tenantId = :tenantId and exists (select 1 from RateChangeLine l
                   where l.tenantId = c.tenantId and l.changeId = c.id and l.hsn like :digits)""")
    long countMatching(@Param("tenantId") UUID tenantId, @Param("digits") String digits);

    /** The newest change date first. */
    @Query("""
            select c from RateChange c
             where c.tenantId = :tenantId and exists (select 1 from RateChangeLine l
                   where l.tenantId = c.tenantId and l.changeId = c.id and l.hsn like :digits)
             order by c.effectiveFrom desc, c.id desc""")
    List<RateChange> findMatching(@Param("tenantId") UUID tenantId, @Param("digits") String digits, Pageable page);

    @Query(nativeQuery = true,
            value = "select id, full_name as name from app_user where tenant_id = :tenantId and id in (:ids)")
    List<Person> people(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** One row per code. {@code codes}: digits only, joined by commas. */
    @Query(nativeQuery = true, value = """
            with h as (select distinct unnest(string_to_array(:codes, ',')) as hsn)
            select h.hsn, (select count(*) from item m where m.tenant_id = :tenantId and m.is_active
                           and m.hsn_code like h.hsn || '%') as medicines,
                   s.batch_count as batches, s.stock_qty as "stockQty", s.stock_value as "stockValue",
                   (select count(distinct o.id)
                      from purchase_order o
                      join purchase_order_line l on l.order_id = o.id and l.tenant_id = o.tenant_id
                      join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
                     where o.tenant_id = :tenantId and o.status in ('DRAFT', 'ISSUED') and m.tenant_id = :tenantId and m.is_active
                           and m.hsn_code like h.hsn || '%') as "openOrders"
              from h
              cross join lateral (
                    select count(*) as batch_count, coalesce(sum(sb.qty), 0) as stock_qty,
                           coalesce(sum(round(sb.qty * coalesce(b.landed_cost, b.purchase_rate, 0), 4)), 0) as stock_value
                      from stock_balance sb
                      join batch b on b.id = sb.batch_id and b.tenant_id = sb.tenant_id
                      join item m on m.id = b.item_id and m.tenant_id = b.tenant_id
                     where sb.tenant_id = :tenantId and sb.qty > 0 and m.tenant_id = :tenantId and m.is_active
                           and m.hsn_code like h.hsn || '%') s""")
    List<Impact> impact(@Param("tenantId") UUID tenantId, @Param("codes") String codes);

    /** Over all the codes at once, so a medicine matched by two of them (3004 and 30049099) counts once. */
    @Query(nativeQuery = true, value = """
            select cast(null as text) as hsn, (select count(*) from item m where m.tenant_id = :tenantId and m.is_active
                           and exists (select 1 from unnest(string_to_array(:codes, ',')) as h(hsn)
                                        where m.hsn_code like h.hsn || '%')) as medicines,
                   s.batch_count as batches, s.stock_qty as "stockQty", s.stock_value as "stockValue",
                   (select count(distinct o.id)
                      from purchase_order o
                      join purchase_order_line l on l.order_id = o.id and l.tenant_id = o.tenant_id
                      join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
                     where o.tenant_id = :tenantId and o.status in ('DRAFT', 'ISSUED') and m.tenant_id = :tenantId and m.is_active
                           and exists (select 1 from unnest(string_to_array(:codes, ',')) as h(hsn)
                                        where m.hsn_code like h.hsn || '%')) as "openOrders"
              from (select count(*) as batch_count, coalesce(sum(sb.qty), 0) as stock_qty,
                           coalesce(sum(round(sb.qty * coalesce(b.landed_cost, b.purchase_rate, 0), 4)), 0) as stock_value
                      from stock_balance sb
                      join batch b on b.id = sb.batch_id and b.tenant_id = sb.tenant_id
                      join item m on m.id = b.item_id and m.tenant_id = b.tenant_id
                     where sb.tenant_id = :tenantId and sb.qty > 0 and m.tenant_id = :tenantId and m.is_active
                           and exists (select 1 from unnest(string_to_array(:codes, ',')) as h(hsn)
                                        where m.hsn_code like h.hsn || '%')) s""")
    Impact totals(@Param("tenantId") UUID tenantId, @Param("codes") String codes);
}
