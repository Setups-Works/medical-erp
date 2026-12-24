package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Held bills (POS-09): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well so the tenant-leading
 * indexes are used. Reads join the branch name; line count and quantity total are worked out from the lines. Never
 * string-concatenates a value: only fixed SQL fragments are joined.
 */
@Repository
public class HeldBillStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID heldBy, String label, UUID partyId,
            String customerName, String notes, String status, Instant heldAt, Instant discardedAt, UUID discardedBy,
            UUID idempotencyKey, long version, int lineCount, BigDecimal qtyTotal) {
    }

    public record Line(int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, BigDecimal qty,
            BigDecimal freeQty, BigDecimal mrp, BigDecimal rate, BigDecimal discountPct) {
    }

    public record NewBill(UUID tenantId, UUID branchId, UUID heldBy, String label, UUID partyId, String customerName,
            String notes, UUID idempotencyKey, Instant now) {
    }

    /** List filters; {@code status} null = all, {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID branchId, UUID heldBy, String pattern) {
    }

    public record Counts(long open, long discarded) {
    }

    private static final String SELECT = """
            select h.id, h.branch_id, b.name as branch_name, h.held_by, h.label, h.party_id, h.customer_name, h.notes,
                   h.status, h.held_at, h.discarded_at, h.discarded_by, h.idempotency_key, h.version,
                   (select count(*) from held_bill_line l
                     where l.tenant_id = h.tenant_id and l.held_bill_id = h.id) as line_count,
                   (select coalesce(sum(l.qty), 0) from held_bill_line l
                     where l.tenant_id = h.tenant_id and l.held_bill_id = h.id) as qty_total
              from held_bill h
              join branch b on b.id = h.branch_id and b.tenant_id = h.tenant_id
             where h.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    HeldBillStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The bill of this tenant; {@code forUpdate} locks the row so two discards can't interleave. */
    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and h.id = :id" + (forUpdate ? " for update of h" : ""),
                tenant(tenantId).addValue("id", id), HeldBillStore::header).stream().findFirst();
    }

    /** A retried hold: the bill this person already made with this key. */
    public Optional<Header> findByIdempotencyKey(UUID tenantId, UUID heldBy, UUID key) {
        return jdbc.query(SELECT + " and h.held_by = :heldBy and h.idempotency_key = :key",
                tenant(tenantId).addValue("heldBy", heldBy).addValue("key", key), HeldBillStore::header).stream()
                .findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID heldBillId) {
        return jdbc.query("""
                select l.line_no, l.item_id, l.item_name, l.batch_id, l.batch_no, l.qty, l.free_qty, l.mrp, l.rate,
                       l.discount_pct
                  from held_bill_line l
                 where l.tenant_id = :tenantId and l.held_bill_id = :billId order by l.line_no""",
                tenant(tenantId).addValue("billId", heldBillId),
                (rs, n) -> new Line(rs.getInt("line_no"), rs.getObject("item_id", UUID.class),
                        rs.getString("item_name"), rs.getObject("batch_id", UUID.class), rs.getString("batch_no"),
                        rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty"), rs.getBigDecimal("mrp"),
                        rs.getBigDecimal("rate"), rs.getBigDecimal("discount_pct")));
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        Long n = jdbc.queryForObject("select count(*) from held_bill h where h.tenant_id = :tenantId" + filter(f, p), p,
                Long.class);
        return n == null ? 0 : n;
    }

    /** Newest first; ties by id (UUIDv7, time-ordered) so pages never overlap. */
    public List<Header> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + filter(f, p) + " order by h.held_at desc, h.id desc offset :offset limit :limit", p,
                HeldBillStore::header);
    }

    /** Open (HELD) and DISCARDED bills for the summary strip, within the branch / person scope only. */
    public Counts counts(UUID tenantId, UUID branchId, UUID heldBy) {
        MapSqlParameterSource p = tenant(tenantId);
        String scope = filter(new Filter(null, branchId, heldBy, null), p);
        return jdbc.query("""
                select count(*) filter (where h.status = 'HELD') as open_count,
                       count(*) filter (where h.status = 'DISCARDED') as discarded_count
                  from held_bill h where h.tenant_id = :tenantId""" + scope, p,
                (rs, n) -> new Counts(rs.getLong("open_count"), rs.getLong("discarded_count"))).get(0);
    }

    /** Bills waiting at one branch: the limit on open held bills counts these. */
    public long countOpen(UUID tenantId, UUID branchId) {
        Long n = jdbc.queryForObject("""
                select count(*) from held_bill h
                 where h.tenant_id = :tenantId and h.branch_id = :branchId and h.status = 'HELD'""",
                tenant(tenantId).addValue("branchId", branchId), Long.class);
        return n == null ? 0 : n;
    }

    /** Serialises holds at one branch for the rest of the transaction, so two at once can't both pass the limit. */
    public void lockBranchForHold(UUID tenantId, UUID branchId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(:key, 0))",
                new MapSqlParameterSource("key", "held-bill:" + tenantId + ":" + branchId), rs -> null);
    }

    public UUID insert(NewBill b, List<NewLine> lines) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(b.now());
        jdbc.update("""
                insert into held_bill (id, tenant_id, branch_id, held_by, label, party_id, customer_name, notes, status,
                                       held_at, idempotency_key, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :heldBy, :label, :partyId, :customerName, :notes, 'HELD', :now, :key,
                        :now, :heldBy, :now, :heldBy)""",
                tenant(b.tenantId()).addValue("id", id).addValue("branchId", b.branchId())
                        .addValue("heldBy", b.heldBy()).addValue("label", b.label()).addValue("partyId", b.partyId())
                        .addValue("customerName", b.customerName()).addValue("notes", b.notes())
                        .addValue("key", b.idempotencyKey()).addValue("now", now));
        int lineNo = 1;
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into held_bill_line (id, tenant_id, held_bill_id, line_no, item_id, item_name, batch_id,
                                                batch_no, qty, free_qty, mrp, rate, discount_pct, created_at,
                                                created_by, updated_at, updated_by)
                    values (:id, :tenantId, :billId, :lineNo, :itemId, :itemName, :batchId, :batchNo, :qty, :freeQty,
                            :mrp, :rate, :discountPct, :now, :heldBy, :now, :heldBy)""",
                    tenant(b.tenantId()).addValue("id", Uuids.v7()).addValue("billId", id).addValue("lineNo", lineNo++)
                            .addValue("itemId", l.itemId()).addValue("itemName", l.itemName())
                            .addValue("batchId", l.batchId()).addValue("batchNo", l.batchNo()).addValue("qty", l.qty())
                            .addValue("freeQty", l.freeQty()).addValue("mrp", l.mrp()).addValue("rate", l.rate())
                            .addValue("discountPct", l.discountPct()).addValue("now", now)
                            .addValue("heldBy", b.heldBy()));
        }
        return id;
    }

    /** HELD to DISCARDED; the caller has already checked the status under the row lock. */
    public void markDiscarded(UUID tenantId, UUID id, UUID userId, Instant now) {
        jdbc.update("""
                update held_bill set status = 'DISCARDED', discarded_at = :now, discarded_by = :userId,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** A line as it is saved: names and batch number are the server's snapshot, numbers are as the POS sent them. */
    public record NewLine(UUID itemId, String itemName, UUID batchId, String batchNo, BigDecimal qty,
            BigDecimal freeQty, BigDecimal mrp, BigDecimal rate, BigDecimal discountPct) {
    }

    /** The LIKE pattern for a typed search: case-insensitive "contains", with the wildcards escaped. */
    public static String likePattern(String search) {
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static String filter(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        if (f.status() != null) {
            c.add("h.status = :status");
            p.addValue("status", f.status());
        }
        if (f.branchId() != null) {
            c.add("h.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.heldBy() != null) {
            c.add("h.held_by = :heldByFilter");
            p.addValue("heldByFilter", f.heldBy());
        }
        if (f.pattern() != null) {
            c.add("(lower(h.label) like :pattern escape '\\' or lower(h.customer_name) like :pattern escape '\\'"
                    + " or exists (select 1 from held_bill_line l where l.tenant_id = h.tenant_id"
                    + " and l.held_bill_id = h.id and lower(l.item_name) like :pattern escape '\\'))");
            p.addValue("pattern", f.pattern());
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }

    private static Header header(ResultSet rs, int n) throws SQLException {
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getString("branch_name"), rs.getObject("held_by", UUID.class), rs.getString("label"),
                rs.getObject("party_id", UUID.class), rs.getString("customer_name"), rs.getString("notes"),
                rs.getString("status"), instant(rs, "held_at"), instant(rs, "discarded_at"),
                rs.getObject("discarded_by", UUID.class), rs.getObject("idempotency_key", UUID.class),
                rs.getLong("version"), rs.getInt("line_count"), rs.getBigDecimal("qty_total"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
