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
 * Purchase orders (PUR-01): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. Reads join the
 * branch and supplier names the screens show. Never string-concatenates a value: only fixed SQL fragments are joined.
 */
@Repository
public class PurchaseOrderStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            UUID supplierId, String supplierCode, String supplierName, LocalDate expectedDate, String notes,
            String status, BigDecimal subtotal, Instant issuedAt, Instant cancelledAt, String cancelReason,
            Instant createdAt, long version, int lineCount) {
    }

    /** {@code receivedQty}: what goods received notes brought in against the line; cancelled notes don't count. */
    public record Line(int lineNo, UUID itemId, String itemCode, String itemName, BigDecimal qty, BigDecimal rate,
            BigDecimal amount, BigDecimal receivedQty) {
    }

    /** A line as it is saved: the amount is already worked out by the rules. */
    public record NewLine(UUID itemId, BigDecimal qty, BigDecimal rate, BigDecimal amount) {
    }

    public record NewOrder(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate docDate, UUID supplierId,
            LocalDate expectedDate, String notes, BigDecimal subtotal, UUID idempotencyKey, UUID userId, Instant now) {
    }

    /** List filters; every one is optional. {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID supplierId, UUID branchId, String pattern, LocalDate from, LocalDate to) {
    }

    private static final String SELECT = """
            select o.id, o.branch_id, b.name as branch_name, o.fy_id, o.doc_no, o.doc_date, o.party_id,
                   p.code as supplier_code, p.name as supplier_name, o.expected_date, o.notes, o.status, o.subtotal,
                   o.issued_at, o.cancelled_at, o.cancel_reason, o.created_at, o.version,
                   (select count(*) from purchase_order_line l
                     where l.tenant_id = o.tenant_id and l.order_id = o.id) as line_count
              from purchase_order o
              join branch b on b.id = o.branch_id and b.tenant_id = o.tenant_id
              join party p on p.id = o.party_id and p.tenant_id = o.tenant_id
             where o.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseOrderStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The order of this tenant; {@code forUpdate} locks the row so two status changes can't interleave. */
    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and o.id = :id" + (forUpdate ? " for update of o" : ""),
                tenant(tenantId).addValue("id", id), PurchaseOrderStore::header).stream().findFirst();
    }

    public Optional<Header> findByIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + " and o.idempotency_key = :key", tenant(tenantId).addValue("key", key),
                PurchaseOrderStore::header).stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID orderId) {
        return jdbc.query("""
                select l.line_no, l.item_id, i.code as item_code, i.name as item_name, l.qty, l.rate, l.amount,
                       (select coalesce(sum(a.qty), 0)
                          from goods_receipt_order_alloc a
                          join goods_receipt g on g.id = a.receipt_id and g.tenant_id = a.tenant_id
                         where a.tenant_id = l.tenant_id and a.order_line_id = l.id and g.status <> 'CANCELLED') as received_qty
                  from purchase_order_line l
                  join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.order_id = :orderId order by l.line_no""",
                tenant(tenantId).addValue("orderId", orderId),
                (rs, n) -> new Line(rs.getInt("line_no"), rs.getObject("item_id", UUID.class),
                        rs.getString("item_code"), rs.getString("item_name"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("rate"), rs.getBigDecimal("amount"), rs.getBigDecimal("received_qty")));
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
                + " order by o.doc_date desc, o.created_at desc, o.id desc offset :offset limit :limit", p,
                PurchaseOrderStore::header);
    }

    public UUID insert(NewOrder o, List<NewLine> lines) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(o.now());
        jdbc.update("""
                insert into purchase_order (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, expected_date,
                                            notes, status, subtotal, idempotency_key, created_at, created_by,
                                            updated_at, updated_by)
                values (:id, :tenantId, :branchId, :fyId, :docNo, :docDate, :supplierId, :expectedDate, :notes,
                        'DRAFT', :subtotal, :key, :now, :userId, :now, :userId)""",
                tenant(o.tenantId()).addValue("id", id).addValue("branchId", o.branchId()).addValue("fyId", o.fyId())
                        .addValue("docNo", o.docNo()).addValue("docDate", o.docDate())
                        .addValue("supplierId", o.supplierId()).addValue("expectedDate", o.expectedDate())
                        .addValue("notes", o.notes()).addValue("subtotal", o.subtotal())
                        .addValue("key", o.idempotencyKey()).addValue("now", now).addValue("userId", o.userId()));
        insertLines(o.tenantId(), id, lines, o.userId(), now);
        return id;
    }

    /** Header and lines of a draft; the caller holds the row lock and has checked it is still a draft. */
    public void update(UUID tenantId, UUID id, UUID supplierId, LocalDate expectedDate, String notes, BigDecimal subtotal,
            List<NewLine> lines, UUID userId, Instant at) {
        Timestamp now = Timestamp.from(at);
        jdbc.update("""
                update purchase_order set party_id = :supplierId, expected_date = :expectedDate, notes = :notes,
                       subtotal = :subtotal, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'DRAFT'""",
                tenant(tenantId).addValue("id", id).addValue("supplierId", supplierId)
                        .addValue("expectedDate", expectedDate).addValue("notes", notes).addValue("subtotal", subtotal)
                        .addValue("now", now).addValue("userId", userId));
        jdbc.update("delete from purchase_order_line where tenant_id = :tenantId and order_id = :id",
                tenant(tenantId).addValue("id", id));
        insertLines(tenantId, id, lines, userId, now);
    }

    private void insertLines(UUID tenantId, UUID orderId, List<NewLine> lines, UUID userId, Timestamp now) {
        int lineNo = 1;
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into purchase_order_line (id, tenant_id, order_id, line_no, item_id, qty, rate, amount,
                                                     created_at, created_by, updated_at, updated_by)
                    values (:id, :tenantId, :orderId, :lineNo, :itemId, :qty, :rate, :amount, :now, :userId, :now,
                            :userId)""",
                    tenant(tenantId).addValue("id", Uuids.v7()).addValue("orderId", orderId).addValue("lineNo", lineNo++)
                            .addValue("itemId", l.itemId()).addValue("qty", l.qty()).addValue("rate", l.rate())
                            .addValue("amount", l.amount()).addValue("now", now).addValue("userId", userId));
        }
    }

    public void markIssued(UUID tenantId, UUID id, UUID userId, Instant now) {
        jdbc.update("""
                update purchase_order set status = 'ISSUED', issued_at = :now, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void markCancelled(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update purchase_order set status = 'CANCELLED', cancelled_at = :now, cancel_reason = :reason,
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
            c.add("o.status = :status");
            p.addValue("status", f.status());
        }
        if (f.supplierId() != null) {
            c.add("o.party_id = :supplierId");
            p.addValue("supplierId", f.supplierId());
        }
        if (f.branchId() != null) {
            c.add("o.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.pattern() != null) {
            c.add("(lower(o.doc_no) like :pattern escape '\\' or lower(p.name) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.from() != null) {
            c.add("o.doc_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("o.doc_date <= :to");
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
                rs.getDate("doc_date").toLocalDate(), rs.getObject("party_id", UUID.class),
                rs.getString("supplier_code"), rs.getString("supplier_name"),
                rs.getDate("expected_date") == null ? null : rs.getDate("expected_date").toLocalDate(),
                rs.getString("notes"), rs.getString("status"), rs.getBigDecimal("subtotal"),
                instant(rs, "issued_at"), instant(rs, "cancelled_at"), rs.getString("cancel_reason"),
                instant(rs, "created_at"), rs.getLong("version"), rs.getInt("line_count"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
