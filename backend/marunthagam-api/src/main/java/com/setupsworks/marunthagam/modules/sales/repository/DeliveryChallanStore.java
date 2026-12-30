package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Delivery challans (DOC-01, WHS-05, WHS-20): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well.
 * Never string-concatenates a value: only fixed SQL fragments are joined.
 */
@Repository
public class DeliveryChallanStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            UUID orderId, String orderNo, UUID customerId, String customerCode, String customerName, String status,
            int parcels, String notes, UUID transporterId, String transporterName, String vehicleNo, String lrNo,
            LocalDate lrDate, Instant packedAt, Instant dispatchedAt, Instant deliveredAt, String receivedBy,
            Instant cancelledAt, String cancelReason, long version, int lineCount, UUID invoiceId, String invoiceNo) {
    }

    public record Line(int lineNo, UUID orderLineId, UUID itemId, String itemCode, String itemName, BigDecimal qty,
            BigDecimal freeQty) {
    }

    public record NewLine(UUID orderLineId, UUID itemId, BigDecimal qty, BigDecimal freeQty) {
    }

    public record NewChallan(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate docDate, UUID orderId,
            UUID customerId, int parcels, String notes, UUID idempotencyKey, UUID userId, Instant now) {
    }

    /** An order line with how much of it is already on live challans, for "what is left to pack". */
    public record OrderLineLeft(UUID orderLineId, int lineNo, UUID itemId, String itemCode, String itemName,
            BigDecimal qty, BigDecimal freeQty, BigDecimal packedQty, BigDecimal packedFreeQty) {
    }

    /** List filters; every one is optional. {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID customerId, UUID branchId, UUID orderId, String pattern, LocalDate from,
            LocalDate to) {
    }

    private static final String SELECT = """
            select c.id, c.branch_id, b.name as branch_name, c.fy_id, c.doc_no, c.doc_date, c.order_id,
                   o.doc_no as order_no, c.party_id, p.code as customer_code, p.name as customer_name, c.status,
                   c.parcels, c.notes, c.transporter_id, t.name as transporter_name, c.vehicle_no, c.lr_no, c.lr_date,
                   c.packed_at, c.dispatched_at, c.delivered_at, c.received_by, c.cancelled_at, c.cancel_reason,
                   c.version, inv.id as invoice_id, inv.doc_no as invoice_no,
                   (select count(*) from delivery_challan_line l
                     where l.tenant_id = c.tenant_id and l.challan_id = c.id) as line_count
              from delivery_challan c
              join branch b on b.id = c.branch_id and b.tenant_id = c.tenant_id
              join sales_order o on o.id = c.order_id and o.tenant_id = c.tenant_id
              join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
              left join transporter t on t.id = c.transporter_id and t.tenant_id = c.tenant_id
              left join sales_invoice inv on inv.id = c.sales_invoice_id and inv.tenant_id = c.tenant_id and inv.status <> 'CANCELLED'
             where c.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    DeliveryChallanStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and c.id = :id" + (forUpdate ? " for update of c" : ""),
                tenant(tenantId).addValue("id", id), DeliveryChallanStore::header).stream().findFirst();
    }

    public Optional<Header> findByIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + " and c.idempotency_key = :key", tenant(tenantId).addValue("key", key),
                DeliveryChallanStore::header).stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID challanId) {
        return jdbc.query("""
                select l.line_no, l.order_line_id, l.item_id, i.code as item_code, i.name as item_name, l.qty, l.free_qty
                  from delivery_challan_line l
                  join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.challan_id = :challanId order by l.line_no""",
                tenant(tenantId).addValue("challanId", challanId),
                (rs, n) -> new Line(rs.getInt("line_no"), rs.getObject("order_line_id", UUID.class),
                        rs.getObject("item_id", UUID.class), rs.getString("item_code"), rs.getString("item_name"),
                        rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty")));
    }

    /** The order's lines with what live (not cancelled) challans have already taken. */
    public List<OrderLineLeft> orderLinesLeft(UUID tenantId, UUID orderId) {
        return jdbc.query("""
                select ol.id, ol.line_no, ol.item_id, i.code as item_code, i.name as item_name, ol.qty, ol.free_qty,
                       coalesce((select sum(cl.qty) from delivery_challan_line cl
                                   join delivery_challan c on c.id = cl.challan_id and c.tenant_id = cl.tenant_id
                                  where cl.tenant_id = ol.tenant_id and cl.order_line_id = ol.id
                                    and c.status <> 'CANCELLED'), 0) as packed_qty,
                       coalesce((select sum(cl.free_qty) from delivery_challan_line cl
                                   join delivery_challan c on c.id = cl.challan_id and c.tenant_id = cl.tenant_id
                                  where cl.tenant_id = ol.tenant_id and cl.order_line_id = ol.id
                                    and c.status <> 'CANCELLED'), 0) as packed_free_qty
                  from sales_order_line ol
                  join item i on i.id = ol.item_id and i.tenant_id = ol.tenant_id
                 where ol.tenant_id = :tenantId and ol.order_id = :orderId order by ol.line_no""",
                tenant(tenantId).addValue("orderId", orderId),
                (rs, n) -> new OrderLineLeft(rs.getObject("id", UUID.class), rs.getInt("line_no"),
                        rs.getObject("item_id", UUID.class), rs.getString("item_code"), rs.getString("item_name"),
                        rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty"), rs.getBigDecimal("packed_qty"),
                        rs.getBigDecimal("packed_free_qty")));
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
                + " order by c.doc_date desc, c.created_at desc, c.id desc offset :offset limit :limit", p,
                DeliveryChallanStore::header);
    }

    public UUID insert(NewChallan c, List<NewLine> lines) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(c.now());
        jdbc.update("""
                insert into delivery_challan (id, tenant_id, branch_id, fy_id, doc_no, doc_date, order_id, party_id,
                                              status, parcels, notes, packed_at, idempotency_key, created_at, created_by,
                                              updated_at, updated_by)
                values (:id, :tenantId, :branchId, :fyId, :docNo, :docDate, :orderId, :customerId, 'PACKED', :parcels,
                        :notes, :now, :key, :now, :userId, :now, :userId)""",
                tenant(c.tenantId()).addValue("id", id).addValue("branchId", c.branchId()).addValue("fyId", c.fyId())
                        .addValue("docNo", c.docNo()).addValue("docDate", c.docDate())
                        .addValue("orderId", c.orderId()).addValue("customerId", c.customerId())
                        .addValue("parcels", c.parcels()).addValue("notes", c.notes()).addValue("key", c.idempotencyKey())
                        .addValue("now", now).addValue("userId", c.userId()));
        int lineNo = 1;
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into delivery_challan_line (id, tenant_id, challan_id, line_no, order_line_id, item_id, qty,
                                                       free_qty, created_at, created_by, updated_at, updated_by)
                    values (:id, :tenantId, :challanId, :lineNo, :orderLineId, :itemId, :qty, :freeQty, :now, :userId,
                            :now, :userId)""",
                    tenant(c.tenantId()).addValue("id", Uuids.v7()).addValue("challanId", id).addValue("lineNo", lineNo++)
                            .addValue("orderLineId", l.orderLineId()).addValue("itemId", l.itemId())
                            .addValue("qty", l.qty()).addValue("freeQty", l.freeQty()).addValue("now", now)
                            .addValue("userId", c.userId()));
        }
        return id;
    }

    public void markDispatched(UUID tenantId, UUID id, UUID transporterId, String vehicleNo, String lrNo, LocalDate lrDate,
            UUID userId, Instant now) {
        jdbc.update("""
                update delivery_challan set status = 'DISPATCHED', dispatched_at = :now, transporter_id = :transporterId,
                       vehicle_no = :vehicleNo, lr_no = :lrNo, lr_date = :lrDate, updated_at = :now,
                       updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("transporterId", transporterId)
                        .addValue("vehicleNo", vehicleNo).addValue("lrNo", lrNo).addValue("lrDate", lrDate)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void updateLr(UUID tenantId, UUID id, String lrNo, LocalDate lrDate, UUID userId, Instant now) {
        jdbc.update("""
                update delivery_challan set lr_no = :lrNo, lr_date = :lrDate, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("lrNo", lrNo).addValue("lrDate", lrDate)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void markDelivered(UUID tenantId, UUID id, String receivedBy, UUID userId, Instant now) {
        jdbc.update("""
                update delivery_challan set status = 'DELIVERED', delivered_at = :now, received_by = :receivedBy,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("receivedBy", receivedBy)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** Challans of an order whose goods have left and that no live invoice billed yet, oldest first. */
    public List<Header> billable(UUID tenantId, UUID orderId) {
        return jdbc.query(SELECT + " and c.order_id = :orderId and c.status in ('DISPATCHED', 'DELIVERED') and inv.id is null"
                + " order by c.doc_date, c.created_at, c.id", tenant(tenantId).addValue("orderId", orderId), DeliveryChallanStore::header);
    }

    /** Whether this invoice was made with this Idempotency-Key (a retried request). */
    public boolean invoiceHasKey(UUID tenantId, UUID invoiceId, UUID key) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from sales_invoice where tenant_id = :tenantId and id = :id and idempotency_key = :key)",
                tenant(tenantId).addValue("id", invoiceId).addValue("key", key), Boolean.class));
    }

    /** Ties the challans to the invoice that billed them; the version moves so an open page reloads. */
    public void markInvoiced(UUID tenantId, List<UUID> ids, UUID invoiceId, UUID userId, Instant now) {
        jdbc.update("""
                update delivery_challan set sales_invoice_id = :invoiceId, invoiced_at = :now, updated_at = :now,
                       updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id in (:ids)""",
                tenant(tenantId).addValue("ids", ids).addValue("invoiceId", invoiceId).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
    }

    public void markCancelled(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update delivery_challan set status = 'CANCELLED', cancelled_at = :now, cancel_reason = :reason,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("reason", reason)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** Challans of the tenant by status, for the dispatch register's tabs. */
    public Map<String, Long> countByStatus(UUID tenantId) {
        Map<String, Long> out = new HashMap<>();
        jdbc.query("select status, count(*) as n from delivery_challan where tenant_id = :tenantId group by status",
                tenant(tenantId), rs -> {
                    out.put(rs.getString("status"), rs.getLong("n"));
                });
        return out;
    }

    /** Parcels waiting to go, and the ones that left or arrived between the two instants (today in business time). */
    public Map<String, Long> stageCounts(UUID tenantId, Instant dayStart, Instant dayEnd) {
        Map<String, Long> out = new HashMap<>();
        MapSqlParameterSource p = tenant(tenantId).addValue("start", Timestamp.from(dayStart))
                .addValue("end", Timestamp.from(dayEnd));
        out.put("TO_DISPATCH", jdbc.queryForObject(
                "select count(*) from delivery_challan where tenant_id = :tenantId and status = 'PACKED'", p, Long.class));
        out.put("DISPATCHED", jdbc.queryForObject("""
                select count(*) from delivery_challan where tenant_id = :tenantId
                   and dispatched_at >= :start and dispatched_at < :end""", p, Long.class));
        out.put("DELIVERED", jdbc.queryForObject("""
                select count(*) from delivery_challan where tenant_id = :tenantId
                   and delivered_at >= :start and delivered_at < :end""", p, Long.class));
        return out;
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static String filter(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        if (f.status() != null) {
            c.add("c.status = :status");
            p.addValue("status", f.status());
        }
        if (f.customerId() != null) {
            c.add("c.party_id = :customerId");
            p.addValue("customerId", f.customerId());
        }
        if (f.branchId() != null) {
            c.add("c.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.orderId() != null) {
            c.add("c.order_id = :orderId");
            p.addValue("orderId", f.orderId());
        }
        if (f.pattern() != null) {
            c.add("(lower(c.doc_no) like :pattern escape '\\' or lower(o.doc_no) like :pattern escape '\\'"
                    + " or lower(p.name) like :pattern escape '\\' or lower(coalesce(c.lr_no, '')) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.from() != null) {
            c.add("c.doc_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("c.doc_date <= :to");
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
                rs.getDate("doc_date").toLocalDate(), rs.getObject("order_id", UUID.class), rs.getString("order_no"),
                rs.getObject("party_id", UUID.class), rs.getString("customer_code"), rs.getString("customer_name"),
                rs.getString("status"), rs.getInt("parcels"), rs.getString("notes"),
                rs.getObject("transporter_id", UUID.class), rs.getString("transporter_name"), rs.getString("vehicle_no"),
                rs.getString("lr_no"), rs.getDate("lr_date") == null ? null : rs.getDate("lr_date").toLocalDate(),
                instant(rs, "packed_at"), instant(rs, "dispatched_at"), instant(rs, "delivered_at"),
                rs.getString("received_by"), instant(rs, "cancelled_at"), rs.getString("cancel_reason"),
                rs.getLong("version"), rs.getInt("line_count"), rs.getObject("invoice_id", UUID.class), rs.getString("invoice_no"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
