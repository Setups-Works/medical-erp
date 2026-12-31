package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Open order quantities, medicine and supplier facts for reorder suggestions, and the short book. Under RLS. */
@Repository
public class ReorderQueries {

    public record ItemFacts(UUID id, String code, String name) {
    }

    public record SupplierRate(UUID supplierId, String supplierName, BigDecimal rate) {
    }

    public record Entry(UUID id, UUID branchId, UUID itemId, String itemCode, String itemName, BigDecimal qty,
            String note, String status, UUID purchaseOrderId, Instant createdAt, long version) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ReorderQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Ordered and not yet received, per medicine: issued orders less receipts, plus draft orders not yet sent. */
    public Map<UUID, BigDecimal> onOrder(UUID tenantId, UUID branchId) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        jdbc.query("""
                select l.item_id, sum(greatest(l.qty - coalesce(r.received, 0), 0)) as qty
                  from purchase_order o
                  join purchase_order_line l on l.tenant_id = o.tenant_id and l.order_id = o.id
                  left join (select order_line_id, sum(qty) as received from goods_receipt_order_alloc
                              where tenant_id = :tenantId group by order_line_id) r on r.order_line_id = l.id
                 where o.tenant_id = :tenantId and o.branch_id = :branchId and o.status in ('DRAFT', 'ISSUED')
                 group by l.item_id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId),
                rs -> {
                    out.put(rs.getObject("item_id", UUID.class), rs.getBigDecimal("qty"));
                });
        return out;
    }

    /** The medicines among {@code ids} that can still be ordered: active and not discontinued. */
    public Map<UUID, ItemFacts> orderable(UUID tenantId, Collection<UUID> ids) {
        Map<UUID, ItemFacts> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        jdbc.query("""
                select id, code, name from item
                 where tenant_id = :tenantId and id in (:ids) and is_active and discontinued_at is null""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", ids),
                rs -> {
                    UUID id = rs.getObject("id", UUID.class);
                    out.put(id, new ItemFacts(id, rs.getString("code"), rs.getString("name")));
                });
        return out;
    }

    /**
     * Where to order each medicine: the active supplier of the last posted purchase invoice, else of the latest agreed
     * rate. The rate is that supplier's agreed rate when there is one, else what was last paid.
     */
    public Map<UUID, SupplierRate> suppliers(UUID tenantId, Collection<UUID> ids) {
        Map<UUID, SupplierRate> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        jdbc.query("""
                with bought as (
                    select distinct on (l.item_id) l.item_id, i.party_id, l.rate
                      from purchase_line l
                      join purchase_invoice i on i.tenant_id = l.tenant_id and i.id = l.invoice_id
                     where l.tenant_id = :tenantId and l.item_id in (:ids) and i.status = 'POSTED'
                     order by l.item_id, i.doc_date desc, i.id desc
                ), agreed as (
                    select distinct on (item_id) item_id, party_id from supplier_item_rate
                     where tenant_id = :tenantId and item_id in (:ids)
                     order by item_id, updated_at desc, id desc
                ), chosen as (
                    select coalesce(b.item_id, a.item_id) as item_id, coalesce(b.party_id, a.party_id) as party_id,
                           b.rate as paid
                      from bought b full join agreed a on a.item_id = b.item_id
                )
                select c.item_id, p.id as party_id, p.name, coalesce(r.agreed_rate, c.paid) as rate
                  from chosen c
                  join party p on p.tenant_id = :tenantId and p.id = c.party_id and p.is_active
                  left join supplier_item_rate r
                         on r.tenant_id = :tenantId and r.party_id = c.party_id and r.item_id = c.item_id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", ids),
                rs -> {
                    out.put(rs.getObject("item_id", UUID.class), new SupplierRate(rs.getObject("party_id", UUID.class),
                            rs.getString("name"), rs.getBigDecimal("rate")));
                });
        return out;
    }

    // ------------------------------------------------------------------ short book

    private static final String ENTRY = """
            select s.id, s.branch_id, s.item_id, m.code, m.name, s.qty, s.note, s.status, s.purchase_order_id,
                   s.created_at, s.version
              from short_book_entry s
              join item m on m.tenant_id = s.tenant_id and m.id = s.item_id
             where s.tenant_id = :tenantId""";

    /** Newest first, at most 500. */
    public List<Entry> entries(UUID tenantId, UUID branchId, String status) {
        return jdbc.query(ENTRY + " and s.branch_id = :branchId and s.status = :status"
                + " order by s.created_at desc, s.id limit 500",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("status", status),
                (rs, n) -> entry(rs));
    }

    public Optional<Entry> entry(UUID tenantId, UUID id) {
        return jdbc.query(ENTRY + " and s.id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> entry(rs)).stream()
                .findFirst();
    }

    /** False when the medicine already has an open entry in the branch. */
    public boolean insert(UUID tenantId, UUID id, UUID branchId, UUID itemId, BigDecimal qty, String note, UUID by,
            Instant now) {
        return jdbc.update("""
                insert into short_book_entry (id, tenant_id, branch_id, item_id, qty, note, created_at, created_by,
                                              updated_at, updated_by)
                values (:id, :tenantId, :branchId, :itemId, :qty, :note, :now, :by, :now, :by)
                on conflict (tenant_id, branch_id, item_id) where status = 'OPEN' do nothing""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("itemId", itemId).addValue("qty", qty, Types.NUMERIC)
                        .addValue("note", note, Types.VARCHAR).addValue("by", by, Types.OTHER)
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    /** False when the entry is no longer open or its version moved on. */
    public boolean close(UUID tenantId, UUID id, String status, UUID orderId, long version, UUID by, Instant now) {
        return jdbc.update("""
                update short_book_entry set status = :status, purchase_order_id = :order, updated_at = :now,
                       updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'OPEN' and version = :version""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("status", status)
                        .addValue("order", orderId, Types.OTHER).addValue("version", version)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))) == 1;
    }

    public boolean orderExists(UUID tenantId, UUID orderId, UUID branchId) {
        Integer n = jdbc.queryForObject("""
                select count(*) from purchase_order where tenant_id = :tenantId and id = :id and branch_id = :branchId""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", orderId).addValue("branchId", branchId),
                Integer.class);
        return n != null && n > 0;
    }

    private static Entry entry(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Entry(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getObject("item_id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getBigDecimal("qty"), rs.getString("note"), rs.getString("status"),
                rs.getObject("purchase_order_id", UUID.class), rs.getTimestamp("created_at").toInstant(),
                rs.getLong("version"));
    }
}
