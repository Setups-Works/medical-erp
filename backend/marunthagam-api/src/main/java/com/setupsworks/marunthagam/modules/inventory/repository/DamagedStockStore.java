package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.DamagedStockView;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The damaged stock bucket (MKT-04), read side: what the damaged stock ledger holds per batch, set against what supplier breakage claims already ask for. Plain JDBC
 * under the caller's RLS tenant, filtering on tenant_id as well; every value is a bound parameter.
 */
@Repository
public class DamagedStockStore {

    public record Row(UUID batchId, UUID itemId, UUID branchId, String itemCode, String itemName, String branchName, String batchNo,
            LocalDate expiryDate, BigDecimal damagedQty, BigDecimal claimedQty, BigDecimal unclaimedQty, BigDecimal landedCost,
            BigDecimal purchaseRate, Instant lastDamagedAt) {
    }

    public record Totals(long batchCount, BigDecimal damagedQty, BigDecimal unclaimedQty, BigDecimal value) {
    }

    private static final String FROM = """
              from (select s.batch_id, s.qty,
                           (select sum(v.qty_change) from damaged_stock_movement v
                             where v.tenant_id = s.tenant_id and v.batch_id = s.batch_id and v.kind <> 'PUT_BACK' and v.qty_change > 0) as came_in,
                           (select max(v.occurred_at) from damaged_stock_movement v
                             where v.tenant_id = s.tenant_id and v.batch_id = s.batch_id and v.qty_change > 0) as last_at
                      from damaged_stock_balance s
                     where s.tenant_id = :tenantId and s.qty > 0) d
              join batch b on b.tenant_id = :tenantId and b.id = d.batch_id
              join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
              join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
              left join (select b2.id as batch_id, sum(cl.qty) as qty
                           from batch b2
                           join supplier_claim_line cl on cl.tenant_id = b2.tenant_id and cl.item_id = b2.item_id
                                and lower(btrim(cl.batch_no)) = lower(btrim(b2.batch_no))
                                and cl.expiry_date = b2.expiry_date
                           join supplier_claim c on c.tenant_id = cl.tenant_id and c.id = cl.claim_id
                                and c.branch_id = b2.branch_id and c.claim_type = :claimType
                                and c.status in ('OPEN', 'SUBMITTED', 'SETTLED')
                          where b2.tenant_id = :tenantId
                          group by b2.id) k on k.batch_id = b.id
             where true""";

    private static final String UNCLAIMED = "greatest(least(d.qty, d.came_in - coalesce(k.qty, 0)), 0)";

    private final NamedParameterJdbcTemplate jdbc;

    DamagedStockStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Totals totals(UUID tenantId, String claimType, UUID branchId, String search,
            DamagedStockView view) {
        return jdbc.queryForObject("select count(*) as n, coalesce(sum(d.qty), 0) as qty, coalesce(sum(" + UNCLAIMED
                + "), 0) as unclaimed, coalesce(sum(round(d.qty * coalesce(b.landed_cost, b.purchase_rate, 0), 4)), 0)"
                + " as value" + FROM + filters(branchId, search, view),
                params(tenantId, claimType, branchId, search),
                (rs, n) -> new Totals(rs.getLong("n"), rs.getBigDecimal("qty"), rs.getBigDecimal("unclaimed"),
                        rs.getBigDecimal("value")));
    }

    public boolean keyUsed(UUID tenantId, UUID key) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from damaged_stock_movement where tenant_id = :t and idempotency_key = :key)",
                new MapSqlParameterSource("t", tenantId).addValue("key", key), Boolean.class));
    }

    /** Latest damage first; ties by medicine, batch and id so pages never overlap. */
    public List<Row> page(UUID tenantId, String claimType, UUID branchId, String search,
            DamagedStockView view, int offset, int limit) {
        return jdbc.query("""
                select b.id, b.item_id, b.branch_id, m.code as item_code, m.name as item_name, br.name as branch_name, b.batch_no,
                       b.expiry_date, d.qty as damaged_qty, coalesce(k.qty, 0) as claimed_qty, b.landed_cost,
                       b.purchase_rate, d.last_at, """ + UNCLAIMED + " as unclaimed_qty\n" + FROM + filters(branchId, search, view)
                + " order by d.last_at desc, lower(m.name), b.batch_no, b.id offset :offset limit :limit",
                params(tenantId, claimType, branchId, search).addValue("offset", offset)
                        .addValue("limit", limit),
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getObject("branch_id", UUID.class), rs.getString("item_code"),
                        rs.getString("item_name"), rs.getString("branch_name"), rs.getString("batch_no"),
                        rs.getObject("expiry_date", LocalDate.class), rs.getBigDecimal("damaged_qty"),
                        rs.getBigDecimal("claimed_qty"), rs.getBigDecimal("unclaimed_qty"), rs.getBigDecimal("landed_cost"),
                        rs.getBigDecimal("purchase_rate"), rs.getTimestamp("last_at").toInstant()));
    }

    private static String filters(UUID branchId, String search, DamagedStockView view) {
        return (branchId == null ? "" : " and b.branch_id = :branchId")
                + (search == null ? "" : " and (lower(m.name) like :pattern escape '\\' or lower(m.code) like :pattern "
                        + "escape '\\' or lower(b.batch_no) like :pattern escape '\\')")
                + (view == DamagedStockView.UNCLAIMED ? " and " + UNCLAIMED + " > 0" : "");
    }

    private static MapSqlParameterSource params(UUID tenantId, String claimType, UUID branchId,
            String search) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId)
                .addValue("claimType", claimType).addValue("branchId", branchId);
        if (search != null) {
            p.addValue("pattern", "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%");
        }
        return p;
    }
}
