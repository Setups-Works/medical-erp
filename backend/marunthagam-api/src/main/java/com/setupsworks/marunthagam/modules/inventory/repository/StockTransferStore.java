package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Stock transfers between branches (INV-08 core). Every statement names the tenant; stock moves only as ledger rows. */
@Repository
public class StockTransferStore {

    /** One batch the sending branch can give from, earliest expiry first. */
    public record Source(UUID batchId, String batchNo, LocalDate expiry, BigDecimal mrp, BigDecimal ptr, BigDecimal pts,
            BigDecimal sellingRate, BigDecimal purchaseRate, BigDecimal landedCost, BigDecimal qty) {
    }

    public record Header(UUID id, UUID fromBranchId, String fromBranchName, UUID toBranchId, String toBranchName,
            String docNo, LocalDate docDate, String status, String notes, UUID indentId, Instant dispatchedAt,
            Instant receivedAt, Instant cancelledAt, String cancelReason, long version, long lineCount) {
    }

    /** Who sends or receives, as the challan prints it: the branch's address and its company's name and GSTIN. */
    public record Site(String branchName, String legalName, String gstin, String address, String stateCode) {
    }

    public record Line(UUID id, int lineNo, UUID itemId, String itemName, String hsn, UUID batchId, String batchNo, LocalDate expiry,
            BigDecimal mrp, BigDecimal ptr, BigDecimal pts, BigDecimal sellingRate, BigDecimal purchaseRate,
            BigDecimal landedCost, BigDecimal qty, UUID receivedBatchId) {
    }

    public record NewHeader(UUID tenantId, UUID id, UUID fromBranchId, UUID toBranchId, UUID fyId, String docNo,
            LocalDate docDate, String notes, UUID indentId, UUID by, Instant at) {
    }

    public record Filter(String status, UUID fromBranchId, UUID toBranchId, UUID indentId) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    StockTransferStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Unexpired, active batches of the medicine with stock, earliest expiry first; the balance rows are locked. */
    public List<Source> lockSources(UUID tenantId, UUID branchId, UUID itemId, LocalDate today) {
        return jdbc.query("""
                select b.id, b.batch_no, b.expiry_date, b.mrp, b.ptr, b.pts, b.selling_rate, b.purchase_rate,
                       b.landed_cost, s.qty
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.branch_id = :branch and b.item_id = :item and b.status = 'ACTIVE'
                   and b.expiry_date >= :today and s.qty > 0
                 order by b.expiry_date, b.batch_no, b.id
                   for update of s""",
                new MapSqlParameterSource("t", tenantId).addValue("branch", branchId).addValue("item", itemId)
                        .addValue("today", Date.valueOf(today)),
                (rs, i) -> new Source(rs.getObject("id", UUID.class), rs.getString("batch_no"),
                        rs.getDate("expiry_date").toLocalDate(), rs.getBigDecimal("mrp"), rs.getBigDecimal("ptr"),
                        rs.getBigDecimal("pts"), rs.getBigDecimal("selling_rate"), rs.getBigDecimal("purchase_rate"),
                        rs.getBigDecimal("landed_cost"), rs.getBigDecimal("qty")));
    }

    public void insertHeader(NewHeader h) {
        jdbc.update("""
                insert into stock_transfer (id, tenant_id, from_branch_id, to_branch_id, fy_id, doc_no, doc_date, status,
                    notes, indent_id, dispatched_at, dispatched_by, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :from, :to, :fy, :no, :date, 'IN_TRANSIT', :notes, :indent, :at, :by, :at, :by, :at, :by)""",
                new MapSqlParameterSource("id", h.id()).addValue("t", h.tenantId()).addValue("from", h.fromBranchId())
                        .addValue("to", h.toBranchId()).addValue("fy", h.fyId()).addValue("no", h.docNo())
                        .addValue("date", Date.valueOf(h.docDate())).addValue("notes", h.notes())
                        .addValue("indent", h.indentId(), Types.OTHER).addValue("by", h.by(), Types.OTHER)
                        .addValue("at", Timestamp.from(h.at())));
    }

    public UUID insertLine(UUID tenantId, UUID transferId, int lineNo, UUID itemId, Source s, BigDecimal qty, UUID by,
            Instant at) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into stock_transfer_line (id, tenant_id, transfer_id, line_no, item_id, batch_id, batch_no,
                    expiry_date, mrp, ptr, pts, selling_rate, purchase_rate, landed_cost, qty, created_at, created_by)
                values (:id, :t, :tr, :no, :item, :batch, :bno, :exp, :mrp, :ptr, :pts, :sell, :rate, :landed, :qty, :at, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("tr", transferId)
                        .addValue("no", lineNo).addValue("item", itemId).addValue("batch", s.batchId())
                        .addValue("bno", s.batchNo()).addValue("exp", Date.valueOf(s.expiry()))
                        .addValue("mrp", s.mrp()).addValue("ptr", s.ptr(), Types.NUMERIC).addValue("pts", s.pts(), Types.NUMERIC)
                        .addValue("sell", s.sellingRate(), Types.NUMERIC).addValue("rate", s.purchaseRate())
                        .addValue("landed", s.landedCost()).addValue("qty", qty).addValue("by", by, Types.OTHER)
                        .addValue("at", Timestamp.from(at)));
        return id;
    }

    /** Takes {@code qty} out of the batch (false when it no longer holds that much) and writes the ledger row. */
    public boolean debit(UUID tenantId, UUID branchId, UUID batchId, BigDecimal qty, String movementType, UUID transferId,
            UUID lineId, UUID by, Instant at) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("branch", branchId)
                .addValue("batch", batchId).addValue("qty", qty).addValue("by", by, Types.OTHER)
                .addValue("at", Timestamp.from(at));
        if (jdbc.update("""
                update stock_balance set qty = qty - :qty, updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :t and branch_id = :branch and batch_id = :batch and qty >= :qty""", p) != 1) {
            return false;
        }
        movement(p, qty.negate(), movementType, transferId, lineId);
        return true;
    }

    /** Puts stock into the batch of that identity at the branch (creating it when new) and writes the ledger row. */
    public UUID credit(UUID tenantId, UUID branchId, UUID itemId, Source s, BigDecimal qty, UUID existingBatch,
            UUID transferId, UUID lineId, UUID by, Instant at) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("branch", branchId)
                .addValue("qty", qty).addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at));
        UUID batch = existingBatch;
        if (batch == null) {
            p.addValue("id", Uuids.v7()).addValue("item", itemId).addValue("bno", s.batchNo())
                    .addValue("exp", Date.valueOf(s.expiry())).addValue("mrp", s.mrp())
                    .addValue("ptr", s.ptr(), Types.NUMERIC).addValue("pts", s.pts(), Types.NUMERIC)
                    .addValue("sell", s.sellingRate(), Types.NUMERIC).addValue("rate", s.purchaseRate())
                    .addValue("landed", s.landedCost());
            // The same batch identity at the receiving branch keeps its prices; a new one takes the sender's.
            batch = jdbc.queryForObject("""
                    insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, ptr, pts,
                                       selling_rate, purchase_rate, landed_cost, created_at, created_by, updated_at, updated_by)
                    values (:id, :t, :branch, :item, :bno, :exp, :mrp, :ptr, :pts, :sell, :rate, :landed, :at, :by, :at, :by)
                    on conflict (tenant_id, branch_id, item_id, batch_no, expiry_date, mrp) do update
                       set updated_at = excluded.updated_at, updated_by = excluded.updated_by, version = batch.version + 1
                    returning id""", p, UUID.class);
        }
        p.addValue("batch", batch);
        jdbc.update("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, created_by, updated_at, updated_by)
                values (:batch, :t, :branch, :qty, :at, :by, :at, :by)
                on conflict (batch_id) do update set qty = stock_balance.qty + excluded.qty,
                       updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                       version = stock_balance.version + 1""", p);
        movement(p, qty, "TRANSFER_IN", transferId, lineId);
        return batch;
    }

    private void movement(MapSqlParameterSource p, BigDecimal change, String type, UUID transferId, UUID lineId) {
        p.addValue("mv", Uuids.v7()).addValue("change", change).addValue("type", type).addValue("src", transferId)
                .addValue("line", lineId);
        jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type, source_type,
                       source_id, source_line_id, occurred_at, created_at, created_by)
                values (:mv, :t, :branch, :batch, :change, :type, 'STOCK_TRANSFER', :src, :line, :at, :at, :by)""", p);
    }

    public void setReceivedBatch(UUID tenantId, UUID lineId, UUID batchId) {
        jdbc.update("update stock_transfer_line set received_batch_id = :b where tenant_id = :t and id = :id",
                new MapSqlParameterSource("b", batchId).addValue("t", tenantId).addValue("id", lineId));
    }

    private static final String HEADER = """
            select t.id, t.from_branch_id, fb.name as from_name, t.to_branch_id, tb.name as to_name, t.doc_no, t.doc_date,
                   t.status, t.notes, t.indent_id, t.dispatched_at, t.received_at, t.cancelled_at, t.cancel_reason,
                   t.version, (select count(*) from stock_transfer_line l where l.transfer_id = t.id) as lines
              from stock_transfer t join branch fb on fb.id = t.from_branch_id join branch tb on tb.id = t.to_branch_id
             where t.tenant_id = :t""";

    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(HEADER + " and t.id = :id" + (forUpdate ? " for update of t" : ""),
                new MapSqlParameterSource("t", tenantId).addValue("id", id), StockTransferStore::header).stream().findFirst();
    }

    public List<Header> byIds(UUID tenantId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query(HEADER + " and t.id in (:ids)", new MapSqlParameterSource("t", tenantId).addValue("ids", ids),
                StockTransferStore::header);
    }

    private static String where(Filter f, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder();
        if (f.status() != null) {
            w.append(" and t.status = :status");
            p.addValue("status", f.status());
        }
        if (f.fromBranchId() != null) {
            w.append(" and t.from_branch_id = :from");
            p.addValue("from", f.fromBranchId());
        }
        if (f.toBranchId() != null) {
            w.append(" and t.to_branch_id = :to");
            p.addValue("to", f.toBranchId());
        }
        if (f.indentId() != null) {
            w.append(" and t.indent_id = :indent");
            p.addValue("indent", f.indentId());
        }
        return w.toString();
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        Long n = jdbc.queryForObject("select count(*) from stock_transfer t where t.tenant_id = :t" + where(f, p), p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Header> page(UUID tenantId, Filter f, int offset, int size) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("offset", offset).addValue("size", size);
        return jdbc.query(HEADER + where(f, p) + " order by t.doc_date desc, t.created_at desc, t.id desc offset :offset limit :size",
                p, StockTransferStore::header);
    }

    public List<Line> lines(UUID tenantId, UUID transferId) {
        return jdbc.query("""
                select l.id, l.line_no, l.item_id, i.name as item_name, i.hsn_code, l.batch_id, l.batch_no, l.expiry_date, l.mrp, l.ptr,
                       l.pts, l.selling_rate, l.purchase_rate, l.landed_cost, l.qty, l.received_batch_id
                  from stock_transfer_line l join item i on i.id = l.item_id
                 where l.tenant_id = :t and l.transfer_id = :tr order by l.line_no""",
                new MapSqlParameterSource("t", tenantId).addValue("tr", transferId),
                (rs, n) -> new Line(rs.getObject("id", UUID.class), rs.getInt("line_no"), rs.getObject("item_id", UUID.class),
                        rs.getString("item_name"), rs.getString("hsn_code"), rs.getObject("batch_id", UUID.class), rs.getString("batch_no"),
                        rs.getDate("expiry_date").toLocalDate(), rs.getBigDecimal("mrp"), rs.getBigDecimal("ptr"),
                        rs.getBigDecimal("pts"), rs.getBigDecimal("selling_rate"), rs.getBigDecimal("purchase_rate"),
                        rs.getBigDecimal("landed_cost"), rs.getBigDecimal("qty"), rs.getObject("received_batch_id", UUID.class)));
    }

    /** Receives or cancels: moves the status and bumps the version; false when the version moved on. */
    public boolean finish(UUID tenantId, UUID id, long version, String status, String reason, UUID by, Instant at) {
        Timestamp ts = Timestamp.from(at);
        return jdbc.update("""
                update stock_transfer set status = :status,
                       received_at = case when :status = 'RECEIVED' then :at else received_at end,
                       received_by = case when :status = 'RECEIVED' then :by else received_by end,
                       cancelled_at = case when :status = 'CANCELLED' then :at else cancelled_at end,
                       cancelled_by = case when :status = 'CANCELLED' then :by else cancelled_by end,
                       cancel_reason = case when :status = 'CANCELLED' then :reason else cancel_reason end,
                       updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status = 'IN_TRANSIT'""",
                new MapSqlParameterSource("status", status).addValue("at", ts).addValue("by", by, Types.OTHER)
                        .addValue("reason", reason).addValue("t", tenantId).addValue("id", id).addValue("v", version)) == 1;
    }

    /** The sending and receiving sites of a transfer for the challan (read as the business; the tenant is named). */
    /** The live tax invoice of a transfer between two GSTINs; the taxation module makes it. */
    public Optional<String> taxInvoiceNo(UUID tenantId, UUID transferId) {
        return jdbc.queryForList("select doc_no from transfer_invoice where tenant_id = :t and transfer_id = :id and status = 'POSTED'",
                new MapSqlParameterSource("t", tenantId).addValue("id", transferId), String.class).stream().findFirst();
    }

    public List<Site> sites(UUID tenantId, UUID fromBranchId, UUID toBranchId) {
        return java.util.stream.Stream.of(fromBranchId, toBranchId).map(id -> jdbc.query("""
                select b.name, c.legal_name, c.gstin, b.address_line1, b.address_line2, b.city, b.pin, b.state_code
                  from branch b join company c on c.id = b.company_id and c.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.id = :id""", new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> new Site(
                rs.getString("name"), rs.getString("legal_name"), rs.getString("gstin"),
                java.util.stream.Stream.of(rs.getString("address_line1"), rs.getString("address_line2"), rs.getString("city"), rs.getString("pin"))
                        .filter(x -> x != null && !x.isBlank()).collect(java.util.stream.Collectors.joining(", ")), rs.getString("state_code")))
                .stream().findFirst().orElse(new Site("", "", null, "", ""))).toList();
    }

    private static Header header(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        Timestamp rec = rs.getTimestamp("received_at");
        Timestamp can = rs.getTimestamp("cancelled_at");
        return new Header(rs.getObject("id", UUID.class), rs.getObject("from_branch_id", UUID.class),
                rs.getString("from_name"), rs.getObject("to_branch_id", UUID.class), rs.getString("to_name"),
                rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(), rs.getString("status"), rs.getString("notes"),
                rs.getObject("indent_id", UUID.class), rs.getTimestamp("dispatched_at").toInstant(),
                rec == null ? null : rec.toInstant(), can == null ? null : can.toInstant(), rs.getString("cancel_reason"),
                rs.getLong("version"), rs.getLong("lines"));
    }
}
