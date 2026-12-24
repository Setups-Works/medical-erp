package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Stock aging (INV-16): stock on hand per medicine and age bucket. Read-only; every statement names the tenant. */
@Repository
public class AgingStore {

    public record ItemTotal(UUID itemId, String itemCode, String itemName, BigDecimal qty, BigDecimal value) {
    }

    public record Cell(UUID itemId, int bucket, BigDecimal qty, BigDecimal value, long batches) {
    }

    public record BucketTotal(int bucket, BigDecimal qty, BigDecimal value, long batches) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    AgingStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * {@code bucketSql} is a CASE expression the service builds from configured integer edges only (never from a request), over
     * {@code b} (the batch) and {@code :today}; it yields the bucket index of one batch.
     */
    private static String base(String bucketSql, boolean search) {
        return "with held as (select b.item_id, s.qty, s.qty * coalesce(b.landed_cost, 0) as value, " + bucketSql + " as bucket "
                + "from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id "
                + "join item i on i.id = b.item_id and i.tenant_id = b.tenant_id "
                + "where b.tenant_id = :t and s.qty > 0 and b.status <> 'RECALLED' and b.branch_id in (:branches)"
                + (search ? " and (lower(i.name) like :like escape '\\' or lower(coalesce(i.code, '')) like :like escape '\\')" : "") + ") ";
    }

    private static MapSqlParameterSource params(UUID tenantId, LocalDate today, Collection<UUID> branches, String like) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("today", today).addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches);
        if (like != null) {
            p.addValue("like", like);
        }
        return p;
    }

    public long countItems(UUID tenantId, LocalDate today, Collection<UUID> branches, String like, String bucketSql) {
        Long n = jdbc.queryForObject(base(bucketSql, like != null) + "select count(distinct item_id) from held", params(tenantId, today, branches, like), Long.class);
        return n == null ? 0 : n;
    }

    /** Medicines with stock, largest value first. */
    public List<ItemTotal> items(UUID tenantId, LocalDate today, Collection<UUID> branches, String like, String bucketSql, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, today, branches, like).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(base(bucketSql, like != null) + "select h.item_id, i.code, i.name, sum(h.qty) as qty, sum(h.value) as value from held h join item i on i.id = h.item_id and i.tenant_id = :t "
                + "group by h.item_id, i.code, i.name order by sum(h.value) desc, i.name, h.item_id offset :offset limit :limit", p,
                (rs, n) -> new ItemTotal(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5)));
    }

    /** The cells of the given medicines (one per bucket that holds stock). */
    public List<Cell> cells(UUID tenantId, LocalDate today, Collection<UUID> branches, String like, String bucketSql, Collection<UUID> itemIds) {
        if (itemIds.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource p = params(tenantId, today, branches, like).addValue("ids", itemIds);
        return jdbc.query(base(bucketSql, like != null) + "select item_id, bucket, sum(qty), sum(value), count(*) from held where item_id in (:ids) group by item_id, bucket", p,
                (rs, n) -> new Cell(rs.getObject(1, UUID.class), rs.getInt(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getLong(5)));
    }

    public List<BucketTotal> buckets(UUID tenantId, LocalDate today, Collection<UUID> branches, String like, String bucketSql) {
        return jdbc.query(base(bucketSql, like != null) + "select bucket, sum(qty), sum(value), count(*) from held group by bucket", params(tenantId, today, branches, like),
                (rs, n) -> new BucketTotal(rs.getInt(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getLong(4)));
    }
}
