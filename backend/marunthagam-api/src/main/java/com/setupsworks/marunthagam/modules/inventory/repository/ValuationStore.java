package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.ValuationGroup;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Stock valuation as on a date (INV-10): replays the insert-only ledger. A batch's quantity on the date is the sum of
 * its movements before {@code cutoff} (the start of the next pharmacy day); a batch with no movements by then, or a
 * zero sum, is not stock on that date. Each batch is valued at round(qty x unit cost, 4); {@code stock_unit_cost} gives the
 * unit cost by the business's valuation method. A batch with neither cost counts in
 * {@code missingCostBatches} and adds 0 to the value. Plain JDBC, bound parameters only.
 */
@Repository
public class ValuationStore {

    public record Group(String key, String label, BigDecimal qty, BigDecimal value, long batchCount,
            long missingCostBatches) {
    }

    public record Totals(BigDecimal qty, BigDecimal value, long batchCount, long missingCostBatches,
            long groupCount) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ValuationStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code %s} = the group key, the group label, the filters. */
    private static final String VALUED = """
            with per_batch as (
                select %s as gkey, %s as glabel, sum(mv.qty_change) as qty, uc.unit_cost
                  from batch b
                  join stock_unit_cost(:tenantId, :cutoff) uc on uc.batch_id = b.id
                  join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
                  join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
                  join inventory_movement mv on mv.tenant_id = b.tenant_id and mv.batch_id = b.id
                                            and mv.occurred_at < :cutoff
                 where b.tenant_id = :tenantId%s
                 group by b.id, br.id, br.name, m.id, m.name, uc.unit_cost
                having sum(mv.qty_change) <> 0),
            valued as (
                select gkey, glabel, qty,
                       round(qty * unit_cost, 4) as value,
                       (unit_cost is null) as missing_cost
                  from per_batch)""";

    private static String valued(ValuationGroup by, UUID branchId, String search) {
        String key = by == ValuationGroup.BRANCH ? "br.id::text" : "m.id::text";
        String label = by == ValuationGroup.BRANCH ? "br.name" : "m.name";
        String filters = (branchId == null ? "" : " and b.branch_id = :branchId")
                + (search == null ? "" : " and (lower(m.name) like :pattern escape '\\' or lower(m.code) like :pattern escape '\\')");
        return VALUED.formatted(key, label, filters);
    }

    public Totals totals(UUID tenantId, Instant cutoff, UUID branchId, String search, ValuationGroup by) {
        return jdbc.queryForObject(valued(by, branchId, search) + """
                select coalesce(sum(qty), 0) as qty, coalesce(sum(value), 0) as value, count(*) as batches,
                       count(*) filter (where missing_cost) as missing, count(distinct gkey) as groups
                  from valued""", scope(tenantId, cutoff, branchId, search),
                (rs, n) -> new Totals(rs.getBigDecimal("qty"), rs.getBigDecimal("value"), rs.getLong("batches"),
                        rs.getLong("missing"), rs.getLong("groups")));
    }

    /** By label; ties by key so pages never overlap. */
    public List<Group> groups(UUID tenantId, Instant cutoff, UUID branchId, String search, ValuationGroup by,
            int offset, int limit) {
        MapSqlParameterSource p = scope(tenantId, cutoff, branchId, search).addValue("offset", offset)
                .addValue("limit", limit);
        return jdbc.query(valued(by, branchId, search) + """
                select gkey, glabel, sum(qty) as qty, coalesce(sum(value), 0) as value, count(*) as batches,
                       count(*) filter (where missing_cost) as missing
                  from valued group by gkey, glabel
                 order by lower(glabel), gkey offset :offset limit :limit""", p,
                (rs, n) -> new Group(rs.getString("gkey"), rs.getString("glabel"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("value"), rs.getLong("batches"), rs.getLong("missing")));
    }

    private static MapSqlParameterSource scope(UUID tenantId, Instant cutoff, UUID branchId, String search) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("cutoff",
                Timestamp.from(cutoff));
        if (branchId != null) {
            p.addValue("branchId", branchId);
        }
        if (search != null) {
            p.addValue("pattern", "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%");
        }
        return p;
    }
}
