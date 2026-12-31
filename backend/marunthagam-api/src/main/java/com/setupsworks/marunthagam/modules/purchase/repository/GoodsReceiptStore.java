package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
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
 * Goods received notes (PUR-03): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. Reads join
 * the branch and supplier names the screens show. Never string-concatenates a value: only fixed SQL fragments are joined.
 */
@Repository
public class GoodsReceiptStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            UUID supplierId, String supplierCode, String supplierName, String challanNo, LocalDate challanDate,
            String notes, String status, Instant cancelledAt, String cancelReason, Instant createdAt, long version,
            int lineCount, BigDecimal receivedQty, BigDecimal damagedQty) {
    }

    public record Line(int lineNo, UUID itemId, String itemCode, String itemName, String batchNo, LocalDate mfgDate,
            LocalDate expiryDate, BigDecimal mrp, BigDecimal receivedQty, BigDecimal freeQty, BigDecimal shortQty,
            BigDecimal excessQty, BigDecimal damagedQty, String notes) {
    }

    /** A line as it is saved: every value already parsed and checked by the rules. */
    public record NewLine(UUID itemId, String batchNo, LocalDate mfgDate, LocalDate expiryDate, BigDecimal mrp,
            BigDecimal receivedQty, BigDecimal freeQty, BigDecimal shortQty, BigDecimal excessQty,
            BigDecimal damagedQty, String notes) {
    }

    public record NewReceipt(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate docDate, UUID supplierId,
            String challanNo, LocalDate challanDate, String notes, UUID idempotencyKey, UUID userId, Instant now) {
    }

    /** List filters; every one is optional. {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID supplierId, UUID branchId, String pattern, LocalDate from, LocalDate to) {
    }

    private static final String SELECT = """
            select g.id, g.branch_id, b.name as branch_name, g.fy_id, g.doc_no, g.doc_date, g.party_id,
                   p.code as supplier_code, p.name as supplier_name, g.supplier_challan_no, g.supplier_challan_date,
                   g.notes, g.status, g.cancelled_at, g.cancel_reason, g.created_at, g.version,
                   (select count(*) from goods_receipt_line l
                     where l.tenant_id = g.tenant_id and l.receipt_id = g.id) as line_count,
                   (select coalesce(sum(l.received_qty), 0) from goods_receipt_line l
                     where l.tenant_id = g.tenant_id and l.receipt_id = g.id) as received_qty,
                   (select coalesce(sum(l.damaged_qty), 0) from goods_receipt_line l
                     where l.tenant_id = g.tenant_id and l.receipt_id = g.id) as damaged_qty
              from goods_receipt g
              join branch b on b.id = g.branch_id and b.tenant_id = g.tenant_id
              join party p on p.id = g.party_id and p.tenant_id = g.tenant_id
             where g.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    GoodsReceiptStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The GRN of this tenant; {@code forUpdate} locks the row so two status changes can't interleave. */
    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and g.id = :id" + (forUpdate ? " for update of g" : ""),
                tenant(tenantId).addValue("id", id), GoodsReceiptStore::header).stream().findFirst();
    }

    public Optional<Header> findByIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + " and g.idempotency_key = :key", tenant(tenantId).addValue("key", key),
                GoodsReceiptStore::header).stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID receiptId) {
        return jdbc.query("""
                select l.line_no, l.item_id, i.code as item_code, i.name as item_name, l.batch_no, l.mfg_date,
                       l.expiry_date, l.mrp, l.received_qty, l.free_qty, l.short_qty, l.excess_qty, l.damaged_qty,
                       l.notes
                  from goods_receipt_line l
                  join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.receipt_id = :receiptId order by l.line_no""",
                tenant(tenantId).addValue("receiptId", receiptId),
                (rs, n) -> new Line(rs.getInt("line_no"), rs.getObject("item_id", UUID.class),
                        rs.getString("item_code"), rs.getString("item_name"), rs.getString("batch_no"),
                        date(rs, "mfg_date"), date(rs, "expiry_date"), rs.getBigDecimal("mrp"),
                        rs.getBigDecimal("received_qty"), rs.getBigDecimal("free_qty"), rs.getBigDecimal("short_qty"),
                        rs.getBigDecimal("excess_qty"), rs.getBigDecimal("damaged_qty"), rs.getString("notes")));
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        Long n = jdbc.queryForObject("select count(*) from (" + SELECT + filter(f, p) + ") x", p, Long.class);
        return n == null ? 0 : n;
    }

    /** Newest first; ties by creation then id (UUIDv7, time-ordered) so pages never overlap. */
    public List<Header> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + filter(f, p)
                + " order by g.doc_date desc, g.created_at desc, g.id desc offset :offset limit :limit", p,
                GoodsReceiptStore::header);
    }

    public UUID insert(NewReceipt r, List<NewLine> lines) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(r.now());
        jdbc.update("""
                insert into goods_receipt (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                                           supplier_challan_no, supplier_challan_date, notes, status, idempotency_key,
                                           created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :fyId, :docNo, :docDate, :supplierId, :challanNo, :challanDate,
                        :notes, 'DRAFT', :key, :now, :userId, :now, :userId)""",
                tenant(r.tenantId()).addValue("id", id).addValue("branchId", r.branchId()).addValue("fyId", r.fyId())
                        .addValue("docNo", r.docNo()).addValue("docDate", r.docDate())
                        .addValue("supplierId", r.supplierId()).addValue("challanNo", r.challanNo())
                        .addValue("challanDate", r.challanDate()).addValue("notes", r.notes())
                        .addValue("key", r.idempotencyKey()).addValue("now", now).addValue("userId", r.userId()));
        insertLines(r.tenantId(), id, lines, now, r.userId());
        return id;
    }

    /** The new content of a draft note; its lines are replaced (free their order shares first). */
    public void update(UUID tenantId, UUID id, UUID supplierId, String challanNo, LocalDate challanDate, String notes,
            List<NewLine> lines, UUID userId, Instant at) {
        Timestamp now = Timestamp.from(at);
        jdbc.update("""
                update goods_receipt set party_id = :partyId, supplier_challan_no = :challanNo,
                       supplier_challan_date = :challanDate, notes = :notes, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("partyId", supplierId).addValue("challanNo", challanNo)
                        .addValue("challanDate", challanDate).addValue("notes", notes).addValue("now", now)
                        .addValue("userId", userId));
        jdbc.update("delete from goods_receipt_line where tenant_id = :tenantId and receipt_id = :id",
                tenant(tenantId).addValue("id", id));
        insertLines(tenantId, id, lines, now, userId);
    }

    private void insertLines(UUID tenantId, UUID id, List<NewLine> lines, Timestamp now, UUID userId) {
        int lineNo = 1;
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into goods_receipt_line (id, tenant_id, receipt_id, line_no, item_id, batch_no, mfg_date,
                                                    expiry_date, mrp, received_qty, free_qty, short_qty, excess_qty,
                                                    damaged_qty, notes, created_at, created_by, updated_at, updated_by)
                    values (:id, :tenantId, :receiptId, :lineNo, :itemId, :batchNo, :mfgDate, :expiryDate, :mrp,
                            :received, :free, :short, :excess, :damaged, :notes, :now, :userId, :now, :userId)""",
                    tenant(tenantId).addValue("id", Uuids.v7()).addValue("receiptId", id)
                            .addValue("lineNo", lineNo++).addValue("itemId", l.itemId())
                            .addValue("batchNo", l.batchNo()).addValue("mfgDate", l.mfgDate())
                            .addValue("expiryDate", l.expiryDate()).addValue("mrp", l.mrp())
                            .addValue("received", l.receivedQty()).addValue("free", l.freeQty())
                            .addValue("short", l.shortQty()).addValue("excess", l.excessQty())
                            .addValue("damaged", l.damagedQty()).addValue("notes", l.notes())
                            .addValue("now", now).addValue("userId", userId));
        }
    }

    public void markCancelled(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update goods_receipt set status = 'CANCELLED', cancelled_at = :now, cancel_reason = :reason,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("reason", reason)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static String filter(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        if (f.status() != null) {
            c.add("g.status = :status");
            p.addValue("status", f.status());
        }
        if (f.supplierId() != null) {
            c.add("g.party_id = :supplierId");
            p.addValue("supplierId", f.supplierId());
        }
        if (f.branchId() != null) {
            c.add("g.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.pattern() != null) {
            c.add("(lower(g.doc_no) like :pattern escape '\\' or lower(g.supplier_challan_no) like :pattern escape '\\'"
                    + " or lower(p.name) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.from() != null) {
            c.add("g.doc_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("g.doc_date <= :to");
            p.addValue("to", f.to());
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }

    /** The LIKE pattern for a typed search: case-insensitive "contains", with the wildcards escaped. */
    public static String likePattern(String search) {
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static Header header(ResultSet rs, int n) throws SQLException {
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getString("branch_name"), rs.getObject("fy_id", UUID.class), rs.getString("doc_no"),
                date(rs, "doc_date"), rs.getObject("party_id", UUID.class), rs.getString("supplier_code"),
                rs.getString("supplier_name"), rs.getString("supplier_challan_no"), date(rs, "supplier_challan_date"),
                rs.getString("notes"), rs.getString("status"), instant(rs, "cancelled_at"),
                rs.getString("cancel_reason"), instant(rs, "created_at"), rs.getLong("version"),
                rs.getInt("line_count"), rs.getBigDecimal("received_qty"), rs.getBigDecimal("damaged_qty"));
    }

    private static LocalDate date(ResultSet rs, String column) throws SQLException {
        java.sql.Date d = rs.getDate(column);
        return d == null ? null : d.toLocalDate();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
