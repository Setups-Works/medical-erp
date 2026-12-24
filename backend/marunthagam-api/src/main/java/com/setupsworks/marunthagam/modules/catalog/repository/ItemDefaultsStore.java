package com.setupsworks.marunthagam.modules.catalog.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The price and stock default columns of {@code item} and {@code item_preferred_supplier}, under the RLS tenant. */
@Repository
public class ItemDefaultsStore {

    /** Percentages and lead time are null when not set; suppliers are in rank order. */
    public record Defaults(BigDecimal purchaseDiscountPct, BigDecimal saleDiscountPct, BigDecimal maxDiscountPct,
            BigDecimal minMarkupPct, BigDecimal maxMarkupPct, BigDecimal commissionPct, Integer leadTimeDays,
            List<UUID> preferredSupplierIds, UUID defaultInWarehouseId, UUID defaultOutWarehouseId) {
    }

    public record DiscountCaps(BigDecimal maxDiscountPct) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ItemDefaultsStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Writes a new medicine's defaults, in the transaction that created it. */
    public void save(UUID tenantId, UUID itemId, Defaults d, UUID userId, Instant now) {
        jdbc.update("""
                update item set purchase_discount_pct = :purchase, sale_discount_pct = :sale,
                       max_discount_pct = :max, min_markup_pct = :minMarkup, max_markup_pct = :maxMarkup,
                       commission_pct = :commission, lead_time_days = :lead,
                       default_in_warehouse_id = :inWarehouse, default_out_warehouse_id = :outWarehouse
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", itemId)
                        .addValue("purchase", d.purchaseDiscountPct(), Types.NUMERIC)
                        .addValue("sale", d.saleDiscountPct(), Types.NUMERIC)
                        .addValue("max", d.maxDiscountPct(), Types.NUMERIC)
                        .addValue("minMarkup", d.minMarkupPct(), Types.NUMERIC)
                        .addValue("maxMarkup", d.maxMarkupPct(), Types.NUMERIC)
                        .addValue("commission", d.commissionPct(), Types.NUMERIC)
                        .addValue("lead", d.leadTimeDays(), Types.INTEGER)
                        .addValue("inWarehouse", d.defaultInWarehouseId(), Types.OTHER)
                        .addValue("outWarehouse", d.defaultOutWarehouseId(), Types.OTHER));
        int rank = 1;
        for (UUID supplier : d.preferredSupplierIds()) {
            jdbc.update("""
                    insert into item_preferred_supplier (tenant_id, item_id, rank, party_id, created_at, created_by,
                                                         updated_at, updated_by)
                    values (:tenantId, :item, :rank, :party, :now, :by, :now, :by)""",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("item", itemId).addValue("rank", rank++)
                            .addValue("party", supplier).addValue("by", userId, Types.OTHER)
                            .addValue("now", Timestamp.from(now)));
        }
    }

    public Optional<Defaults> find(UUID tenantId, UUID itemId) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("id", itemId);
        List<UUID> suppliers = jdbc.queryForList(
                "select party_id from item_preferred_supplier where tenant_id = :tenantId and item_id = :id order by rank",
                p, UUID.class);
        return jdbc.query("""
                select purchase_discount_pct, sale_discount_pct, max_discount_pct, min_markup_pct, max_markup_pct,
                       commission_pct, lead_time_days, default_in_warehouse_id, default_out_warehouse_id
                  from item where tenant_id = :tenantId and id = :id""", p,
                (rs, n) -> new Defaults(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3),
                        rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6),
                        rs.getObject(7, Integer.class), suppliers, rs.getObject(8, UUID.class), rs.getObject(9, UUID.class)))
                .stream().findFirst();
    }

    /** The strictest item, category and parent-category cap; an existing item may have no cap. */
    public Optional<DiscountCaps> discountCaps(UUID tenantId, UUID itemId) {
        return jdbc.query("""
                select least(i.max_discount_pct, c.max_discount_pct, parent.max_discount_pct)
                  from item i
                  left join item_category c on c.id = i.category_id and c.tenant_id = i.tenant_id
                                             and c.kind = 'CATEGORY'
                  left join item_category parent on parent.id = c.parent_id and parent.tenant_id = c.tenant_id
                 where i.tenant_id = :tenantId and i.id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", itemId),
                (rs, n) -> new DiscountCaps(rs.getBigDecimal(1))).stream().findFirst();
    }
}
