package com.setupsworks.marunthagam.modules.sales.repository;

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
 * Sales orders (PUR-01): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. Reads join the
 * branch and customer names the screens show. Never string-concatenates a value: only fixed SQL fragments are joined.
 */
@Repository
public class SalesOrderStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            UUID customerId, String customerCode, String customerName, String source, LocalDate expectedDate,
            String notes, String status, BigDecimal subtotal, BigDecimal creditExposure, boolean creditOverrideUsed,
            Instant confirmedAt, Instant cancelledAt, String cancelReason, Instant createdAt, long version,
            int lineCount) {
    }

    public record Line(int lineNo, UUID itemId, String itemCode, String itemName, BigDecimal qty,
            BigDecimal freeQty, BigDecimal rate, BigDecimal discountPct, BigDecimal amount) {
    }

    /** A line as it is saved: the amount is already worked out by the rules. */
    public record NewLine(UUID itemId, BigDecimal qty, BigDecimal freeQty, BigDecimal rate, BigDecimal discountPct,
            BigDecimal amount) {
    }

    public record NewOrder(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate docDate, UUID customerId,
            String source, LocalDate expectedDate, String notes, BigDecimal subtotal, UUID idempotencyKey, UUID userId, Instant now) {
    }

    /** List filters; every one is optional. {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID customerId, UUID branchId, String pattern, LocalDate from, LocalDate to, List<String> sources) {
    }

    private static final String SELECT = """
            select o.id, o.branch_id, b.name as branch_name, o.fy_id, o.doc_no, o.doc_date, o.party_id,
                   p.code as customer_code, p.name as customer_name, o.source, o.expected_date, o.notes, o.status,
                   o.subtotal, o.credit_exposure, o.credit_override_used, o.confirmed_at, o.cancelled_at, o.cancel_reason, o.created_at, o.version,
                   (select count(*) from sales_order_line l
                     where l.tenant_id = o.tenant_id and l.order_id = o.id) as line_count
              from sales_order o
              join branch b on b.id = o.branch_id and b.tenant_id = o.tenant_id
              join party p on p.id = o.party_id and p.tenant_id = o.tenant_id
             where o.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    SalesOrderStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The order of this tenant; {@code forUpdate} locks the row so two status changes can't interleave. */
    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and o.id = :id" + (forUpdate ? " for update of o" : ""),
                tenant(tenantId).addValue("id", id), SalesOrderStore::header).stream().findFirst();
    }

    public List<Header> findAll(UUID tenantId, java.util.Collection<UUID> ids) {
        return ids.isEmpty() ? List.of() : jdbc.query(SELECT + " and o.id in (:ids)", tenant(tenantId).addValue("ids", ids), SalesOrderStore::header);
    }

    public Optional<Header> findByIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + " and o.idempotency_key = :key", tenant(tenantId).addValue("key", key),
                SalesOrderStore::header).stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID orderId) {
        return jdbc.query("""
                select l.line_no, l.item_id, i.code as item_code, i.name as item_name, l.qty, l.free_qty, l.rate,
                       l.discount_pct, l.amount
                  from sales_order_line l
                  join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.order_id = :orderId order by l.line_no""",
                tenant(tenantId).addValue("orderId", orderId),
                (rs, n) -> new Line(rs.getInt("line_no"), rs.getObject("item_id", UUID.class),
                        rs.getString("item_code"), rs.getString("item_name"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("free_qty"), rs.getBigDecimal("rate"), rs.getBigDecimal("discount_pct"),
                        rs.getBigDecimal("amount")));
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
                SalesOrderStore::header);
    }

    public UUID insert(NewOrder o, List<NewLine> lines) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(o.now());
        jdbc.update("""
                insert into sales_order (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, source,
                                            expected_date, notes, status, subtotal, idempotency_key, created_at, created_by,
                                            updated_at, updated_by)
                values (:id, :tenantId, :branchId, :fyId, :docNo, :docDate, :customerId, :source, :expectedDate, :notes,
                        'DRAFT', :subtotal, :key, :now, :userId, :now, :userId)""",
                tenant(o.tenantId()).addValue("id", id).addValue("branchId", o.branchId()).addValue("fyId", o.fyId())
                        .addValue("docNo", o.docNo()).addValue("docDate", o.docDate())
                        .addValue("customerId", o.customerId()).addValue("source", o.source())
                        .addValue("expectedDate", o.expectedDate())
                        .addValue("notes", o.notes()).addValue("subtotal", o.subtotal())
                        .addValue("key", o.idempotencyKey()).addValue("now", now).addValue("userId", o.userId()));
        insertLines(o.tenantId(), id, lines, o.userId(), now);
        return id;
    }

    /** Replaces what a draft says. The number, branch, year and order date never change. */
    public void updateDraft(UUID tenantId, UUID id, UUID customerId, String source, LocalDate expectedDate,
            String notes, BigDecimal subtotal, List<NewLine> lines, UUID userId, Instant at) {
        Timestamp now = Timestamp.from(at);
        jdbc.update("""
                update sales_order set party_id = :customerId, source = :source, expected_date = :expectedDate,
                       notes = :notes, subtotal = :subtotal, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'DRAFT'""",
                tenant(tenantId).addValue("id", id).addValue("customerId", customerId).addValue("source", source)
                        .addValue("expectedDate", expectedDate).addValue("notes", notes).addValue("subtotal", subtotal)
                        .addValue("now", now).addValue("userId", userId));
        jdbc.update("delete from sales_order_line where tenant_id = :tenantId and order_id = :id",
                tenant(tenantId).addValue("id", id));
        insertLines(tenantId, id, lines, userId, now);
    }

    private void insertLines(UUID tenantId, UUID orderId, List<NewLine> lines, UUID userId, Timestamp now) {
        int lineNo = 1;
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into sales_order_line (id, tenant_id, order_id, line_no, item_id, qty, free_qty, rate,
                                                  discount_pct, amount, created_at, created_by, updated_at, updated_by)
                    values (:id, :tenantId, :orderId, :lineNo, :itemId, :qty, :freeQty, :rate, :discountPct, :amount,
                            :now, :userId, :now, :userId)""",
                    tenant(tenantId).addValue("id", Uuids.v7()).addValue("orderId", orderId).addValue("lineNo", lineNo++)
                            .addValue("itemId", l.itemId()).addValue("qty", l.qty()).addValue("freeQty", l.freeQty()).addValue("rate", l.rate())
                            .addValue("discountPct", l.discountPct())
                            .addValue("amount", l.amount()).addValue("now", now).addValue("userId", userId));
        }
    }

    /** The credit check's answer is kept on the order: the exposure it was checked at and whether an override covered it. */
    public void markConfirmed(UUID tenantId, UUID id, BigDecimal exposure, boolean overrideUsed, UUID userId,
            Instant now) {
        jdbc.update("""
                update sales_order set status = 'CONFIRMED', confirmed_at = :now, credit_exposure = :exposure,
                       credit_override_used = :override, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("exposure", exposure).addValue("override", overrideUsed)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** What the customer owes on credit bills already posted (the same figure the counter's credit check uses). */
    public BigDecimal creditOwed(UUID tenantId, UUID customerId) {
        return jdbc.queryForObject("""
                select coalesce(sum(p.amount), 0) from sales_payment p
                  join sales_invoice i on i.id = p.invoice_id and i.tenant_id = p.tenant_id
                 where p.tenant_id = :tenantId and i.party_id = :party and i.status = 'POSTED'
                   and p.tender = 'CREDIT'""", tenant(tenantId).addValue("party", customerId), BigDecimal.class);
    }

    /** The value of the customer's other confirmed orders: promised but not billed, so it counts against the limit. */
    public BigDecimal confirmedValue(UUID tenantId, UUID customerId, UUID exceptId) {
        return jdbc.queryForObject("""
                select coalesce(sum(subtotal), 0) from sales_order
                 where tenant_id = :tenantId and party_id = :party and status = 'CONFIRMED' and id <> :id""",
                tenant(tenantId).addValue("party", customerId).addValue("id", exceptId), BigDecimal.class);
    }

    /** Orders of the tenant by status, for the Wholesale dashboard. */
    public java.util.Map<String, Long> countByStatus(UUID tenantId) {
        java.util.Map<String, Long> out = new java.util.HashMap<>();
        jdbc.query("select status, count(*) as n from sales_order where tenant_id = :tenantId group by status",
                tenant(tenantId), rs -> {
                    out.put(rs.getString("status"), rs.getLong("n"));
                });
        return out;
    }

    public void markCancelled(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update sales_order set status = 'CANCELLED', cancelled_at = :now, cancel_reason = :reason,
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
        if (f.customerId() != null) {
            c.add("o.party_id = :customerId");
            p.addValue("customerId", f.customerId());
        }
        if (f.branchId() != null) {
            c.add("o.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.pattern() != null) {
            c.add("(lower(o.doc_no) like :pattern escape '\\' or lower(p.name) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.sources() != null) {
            c.add("o.source in (:sources)");
            p.addValue("sources", f.sources().isEmpty() ? List.of("-") : f.sources());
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
                rs.getString("customer_code"), rs.getString("customer_name"), rs.getString("source"),
                rs.getDate("expected_date") == null ? null : rs.getDate("expected_date").toLocalDate(),
                rs.getString("notes"), rs.getString("status"), rs.getBigDecimal("subtotal"),
                rs.getBigDecimal("credit_exposure"), rs.getBoolean("credit_override_used"),
                instant(rs, "confirmed_at"), instant(rs, "cancelled_at"), rs.getString("cancel_reason"),
                instant(rs, "created_at"), rs.getLong("version"), rs.getInt("line_count"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
