package com.setupsworks.marunthagam.modules.compliance.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Stock destruction records (CMP-14). Plain JDBC under RLS; every statement names the tenant. */
@Repository
public class StockDestructionStore {

    public record Header(UUID id, UUID branchId, String branchName, String docNo, LocalDate destroyedOn, UUID adjustmentId, String adjustmentNo, String reasonCode, String methodCode, String location,
            String agency, String notes, String status, Instant cancelledAt, String cancelReason, Instant createdAt, long version, BigDecimal totalQty, int lineCount) {
    }

    public record Line(UUID id, int lineNo, UUID adjustmentLineId, UUID batchId, UUID itemId, String itemName, String batchNo, LocalDate expiry, BigDecimal qty) {
    }

    public record Witness(int lineNo, String name, String designation) {
    }

    public record NewHeader(UUID id, UUID branchId, UUID fyId, String docNo, LocalDate destroyedOn, UUID adjustmentId, String adjustmentNo, String reasonCode, String methodCode, String location,
            String agency, String notes, String idempotencyKey) {
    }

    public record NewLine(UUID adjustmentLineId, UUID batchId, UUID itemId, String itemName, String batchNo, LocalDate expiry, BigDecimal qty) {
    }

    private static final String SELECT = """
            select d.id, d.branch_id, b.name, d.doc_no, d.destroyed_on, d.adjustment_id, d.adjustment_no, d.reason_code, d.method_code, d.location, d.agency, d.notes, d.status, d.cancelled_at, d.cancel_reason,
                   d.created_at, d.version, coalesce((select sum(l.qty) from stock_destruction_line l where l.destruction_id = d.id and l.tenant_id = d.tenant_id), 0),
                   (select count(*) from stock_destruction_line l where l.destruction_id = d.id and l.tenant_id = d.tenant_id)
              from stock_destruction d join branch b on b.id = d.branch_id and b.tenant_id = d.tenant_id
             where d.tenant_id = :tenantId """;

    private final NamedParameterJdbcTemplate jdbc;

    StockDestructionStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Header header(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp c = rs.getTimestamp(14);
        return new Header(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getDate(5).toLocalDate(), rs.getObject(6, UUID.class), rs.getString(7), rs.getString(8),
                rs.getString(9), rs.getString(10), rs.getString(11), rs.getString(12), rs.getString(13), c == null ? null : c.toInstant(), rs.getString(15), rs.getTimestamp(16).toInstant(), rs.getLong(17),
                rs.getBigDecimal(18), rs.getInt(19));
    }

    public List<Header> list(UUID tenantId, Collection<UUID> branches, String status, UUID branchId, LocalDate from, LocalDate to, String like, int limit, int offset) {
        MapSqlParameterSource p = filter(tenantId, branches, status, branchId, from, to, like);
        p.addValue("n", limit).addValue("o", offset);
        return jdbc.query(SELECT + where(status, branchId, from, to, like) + " order by d.destroyed_on desc, d.created_at desc, d.id desc limit :n offset :o", p, (rs, n) -> header(rs));
    }

    public long count(UUID tenantId, Collection<UUID> branches, String status, UUID branchId, LocalDate from, LocalDate to, String like) {
        Long n = jdbc.queryForObject("select count(*) from stock_destruction d where d.tenant_id = :tenantId" + where(status, branchId, from, to, like), filter(tenantId, branches, status, branchId, from, to, like), Long.class);
        return n == null ? 0 : n;
    }

    private static String where(String status, UUID branchId, LocalDate from, LocalDate to, String like) {
        return " and d.branch_id in (:branches)" + (status != null ? " and d.status = :status" : "") + (branchId != null ? " and d.branch_id = :branchId" : "") + (from != null ? " and d.destroyed_on >= :from" : "")
                + (to != null ? " and d.destroyed_on <= :to" : "")
                + (like != null ? " and (lower(d.doc_no) like :like escape '\\' or lower(d.adjustment_no) like :like escape '\\' or lower(d.location) like :like escape '\\' or exists (select 1 from stock_destruction_line l where l.destruction_id = d.id and l.tenant_id = d.tenant_id and (lower(l.item_name) like :like escape '\\' or lower(l.batch_no) like :like escape '\\')))" : "");
    }

    private static MapSqlParameterSource filter(UUID tenantId, Collection<UUID> branches, String status, UUID branchId, LocalDate from, LocalDate to, String like) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("branches", branches);
        if (status != null) {
            p.addValue("status", status);
        }
        if (branchId != null) {
            p.addValue("branchId", branchId);
        }
        if (from != null) {
            p.addValue("from", Date.valueOf(from));
        }
        if (to != null) {
            p.addValue("to", Date.valueOf(to));
        }
        if (like != null) {
            p.addValue("like", like);
        }
        return p;
    }

    public Optional<Header> find(UUID tenantId, UUID id, boolean lock) {
        return jdbc.query(SELECT + " and d.id = :id" + (lock ? " for update of d" : ""), new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> header(rs)).stream().findFirst();
    }

    public Optional<Header> findByKey(UUID tenantId, String key) {
        return jdbc.query(SELECT + " and d.idempotency_key = :key", new MapSqlParameterSource("tenantId", tenantId).addValue("key", key), (rs, n) -> header(rs)).stream().findFirst();
    }

    public void lockKey(UUID tenantId, String key) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(:k, 0))", new MapSqlParameterSource("k", "destruction:" + tenantId + ":" + key), Object.class);
    }

    public List<Line> lines(UUID tenantId, UUID id) {
        return jdbc.query("select id, line_no, adjustment_line_id, batch_id, item_id, item_name, batch_no, expiry_date, qty from stock_destruction_line where tenant_id = :tenantId and destruction_id = :id order by line_no",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getInt(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class),
                        rs.getString(6), rs.getString(7), rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate(), rs.getBigDecimal(9)));
    }

    public List<Witness> witnesses(UUID tenantId, UUID id) {
        return jdbc.query("select line_no, name, designation from stock_destruction_witness where tenant_id = :tenantId and destruction_id = :id order by line_no",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> new Witness(rs.getInt(1), rs.getString(2), rs.getString(3)));
    }

    /** Quantity already destroyed per adjustment line, by POSTED records (a cancelled record gives its quantities back). */
    public Map<UUID, BigDecimal> destroyedByLine(UUID tenantId, Collection<UUID> adjustmentIds) {
        if (adjustmentIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.query("""
                select l.adjustment_line_id, sum(l.qty) from stock_destruction_line l join stock_destruction d on d.id = l.destruction_id and d.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and d.status = 'POSTED' and d.adjustment_id in (:ids) group by l.adjustment_line_id""", new MapSqlParameterSource("tenantId", tenantId).addValue("ids", adjustmentIds),
                rs -> {
                    Map<UUID, BigDecimal> m = new java.util.HashMap<>();
                    while (rs.next()) {
                        m.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2));
                    }
                    return m;
                });
    }

    /** Locks the adjustment so two records cannot both claim the last of its quantity. */
    public void lockAdjustment(UUID tenantId, UUID adjustmentId) {
        jdbc.query("select 1 from stock_adjustment where tenant_id = :tenantId and id = :id for update", new MapSqlParameterSource("tenantId", tenantId).addValue("id", adjustmentId), rs -> {
            return null;
        });
    }

    public void insert(UUID tenantId, NewHeader h, List<NewLine> lines, List<Witness> witnesses, UUID userId, Instant now) {
        jdbc.update("""
                insert into stock_destruction (id, tenant_id, branch_id, fy_id, doc_no, destroyed_on, adjustment_id, adjustment_no, reason_code, method_code, location, agency, notes, status, idempotency_key,
                                               created_at, created_by, updated_at, updated_by, version)
                values (:id, :tenantId, :branchId, :fyId, :docNo, :on, :adjId, :adjNo, :reason, :method, :location, :agency, :notes, 'POSTED', :key, :now, :by, :now, :by, 0)""",
                new MapSqlParameterSource("id", h.id()).addValue("tenantId", tenantId).addValue("branchId", h.branchId()).addValue("fyId", h.fyId()).addValue("docNo", h.docNo()).addValue("on", Date.valueOf(h.destroyedOn()))
                        .addValue("adjId", h.adjustmentId()).addValue("adjNo", h.adjustmentNo()).addValue("reason", h.reasonCode()).addValue("method", h.methodCode()).addValue("location", h.location())
                        .addValue("agency", h.agency()).addValue("notes", h.notes()).addValue("key", h.idempotencyKey()).addValue("now", Timestamp.from(now)).addValue("by", userId));
        int no = 1;
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into stock_destruction_line (id, tenant_id, destruction_id, line_no, adjustment_line_id, batch_id, item_id, item_name, batch_no, expiry_date, qty)
                    values (:id, :tenantId, :d, :no, :al, :batch, :item, :name, :bno, :exp, :qty)""",
                    new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId).addValue("d", h.id()).addValue("no", no++).addValue("al", l.adjustmentLineId()).addValue("batch", l.batchId())
                            .addValue("item", l.itemId()).addValue("name", l.itemName()).addValue("bno", l.batchNo()).addValue("exp", l.expiry() == null ? null : Date.valueOf(l.expiry())).addValue("qty", l.qty()));
        }
        for (Witness w : witnesses) {
            jdbc.update("insert into stock_destruction_witness (id, tenant_id, destruction_id, line_no, name, designation) values (:id, :tenantId, :d, :no, :name, :des)",
                    new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId).addValue("d", h.id()).addValue("no", w.lineNo()).addValue("name", w.name()).addValue("des", w.designation()));
        }
    }

    public void cancel(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("update stock_destruction set status = 'CANCELLED', cancelled_at = :now, cancel_reason = :reason, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("reason", reason).addValue("now", Timestamp.from(now)).addValue("by", userId));
    }
}
