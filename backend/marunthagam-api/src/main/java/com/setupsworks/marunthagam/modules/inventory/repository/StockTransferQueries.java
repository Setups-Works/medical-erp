package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlRow;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** Stock transfers between branches (INV-08 core). Every statement names the tenant; stock moves only as ledger rows. */
@Repository
public class StockTransferQueries {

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

    public record Filter(String status, UUID fromBranchId, UUID toBranchId, UUID indentId) {
    }

    private final NativeSql db;

    StockTransferQueries(NativeSql db) {
        this.db = db;
    }

    /** Unexpired, active batches of the medicine with stock, earliest expiry first; the balance rows are locked. */
    public List<Source> lockSources(UUID tenantId, UUID branchId, UUID itemId, LocalDate today) {
        return db.list("""
                select b.id, b.batch_no, b.expiry_date, b.mrp, b.ptr, b.pts, b.selling_rate, b.purchase_rate,
                       b.landed_cost, s.qty
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.branch_id = :branch and b.item_id = :item and b.status = 'ACTIVE'
                   and b.expiry_date >= :today and s.qty > 0
                 order by b.expiry_date, b.batch_no, b.id
                   for update of s""",
                SqlValues.of("t", tenantId).and("branch", branchId).and("item", itemId)
                        .and("today", today),
                row -> new Source(row.uuid("id"), row.text("batch_no"),
                        row.day("expiry_date"), row.decimal("mrp"), row.decimal("ptr"),
                        row.decimal("pts"), row.decimal("selling_rate"), row.decimal("purchase_rate"),
                        row.decimal("landed_cost"), row.decimal("qty")));
    }

    private static final String HEADER = """
            select t.id, t.from_branch_id, fb.name as from_name, t.to_branch_id, tb.name as to_name, t.doc_no, t.doc_date,
                   t.status, t.notes, t.indent_id, t.dispatched_at, t.received_at, t.cancelled_at, t.cancel_reason,
                   t.version, (select count(*) from stock_transfer_line l where l.transfer_id = t.id) as lines
              from stock_transfer t join branch fb on fb.id = t.from_branch_id join branch tb on tb.id = t.to_branch_id
             where t.tenant_id = :t""";

    public Optional<Header> find(UUID tenantId, UUID id) {
        return db.list(HEADER + " and t.id = :id",
                SqlValues.of("t", tenantId).and("id", id), StockTransferQueries::header).stream().findFirst();
    }

    public List<Header> byIds(UUID tenantId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return db.list(HEADER + " and t.id in (:ids)", SqlValues.of("t", tenantId).and("ids", ids),
                StockTransferQueries::header);
    }

    private static String where(Filter f, SqlValues p) {
        StringBuilder w = new StringBuilder();
        if (f.status() != null) {
            w.append(" and t.status = :status");
            p.and("status", f.status());
        }
        if (f.fromBranchId() != null) {
            w.append(" and t.from_branch_id = :from");
            p.and("from", f.fromBranchId());
        }
        if (f.toBranchId() != null) {
            w.append(" and t.to_branch_id = :to");
            p.and("to", f.toBranchId());
        }
        if (f.indentId() != null) {
            w.append(" and t.indent_id = :indent");
            p.and("indent", f.indentId());
        }
        return w.toString();
    }

    public long count(UUID tenantId, Filter f) {
        SqlValues p = SqlValues.of("t", tenantId);
        return db.count("select count(*) from stock_transfer t where t.tenant_id = :t" + where(f, p), p);
    }

    public List<Header> page(UUID tenantId, Filter f, int offset, int size) {
        SqlValues p = SqlValues.of("t", tenantId).and("offset", offset).and("size", size);
        return db.list(HEADER + where(f, p) + " order by t.doc_date desc, t.created_at desc, t.id desc offset :offset limit :size",
                p, StockTransferQueries::header);
    }

    public List<Line> lines(UUID tenantId, UUID transferId) {
        return db.list("""
                select l.id, l.line_no, l.item_id, i.name as item_name, i.hsn_code, l.batch_id, l.batch_no, l.expiry_date, l.mrp, l.ptr,
                       l.pts, l.selling_rate, l.purchase_rate, l.landed_cost, l.qty, l.received_batch_id
                  from stock_transfer_line l join item i on i.id = l.item_id
                 where l.tenant_id = :t and l.transfer_id = :tr order by l.line_no""",
                SqlValues.of("t", tenantId).and("tr", transferId),
                row -> new Line(row.uuid("id"), row.number("line_no"), row.uuid("item_id"),
                        row.text("item_name"), row.text("hsn_code"), row.uuid("batch_id"), row.text("batch_no"),
                        row.day("expiry_date"), row.decimal("mrp"), row.decimal("ptr"),
                        row.decimal("pts"), row.decimal("selling_rate"), row.decimal("purchase_rate"),
                        row.decimal("landed_cost"), row.decimal("qty"), row.uuid("received_batch_id")));
    }

    /** The live tax invoice of a transfer between two GSTINs; the taxation module makes it. */
    public Optional<String> taxInvoiceNo(UUID tenantId, UUID transferId) {
        return db.list("select doc_no from transfer_invoice where tenant_id = :t and transfer_id = :id and status = 'POSTED'",
                SqlValues.of("t", tenantId).and("id", transferId), row -> row.text(0)).stream().findFirst();
    }

    public List<Site> sites(UUID tenantId, UUID fromBranchId, UUID toBranchId) {
        return java.util.stream.Stream.of(fromBranchId, toBranchId).map(id -> db.list("""
                select b.name, c.legal_name, c.gstin, b.address_line1, b.address_line2, b.city, b.pin, b.state_code
                  from branch b join company c on c.id = b.company_id and c.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.id = :id""", SqlValues.of("t", tenantId).and("id", id), row -> new Site(
                row.text("name"), row.text("legal_name"), row.text("gstin"),
                java.util.stream.Stream.of(row.text("address_line1"), row.text("address_line2"), row.text("city"), row.text("pin"))
                        .filter(x -> x != null && !x.isBlank()).collect(java.util.stream.Collectors.joining(", ")), row.text("state_code")))
                .stream().findFirst().orElse(new Site("", "", null, "", ""))).toList();
    }

    private static Header header(SqlRow row) {
        Instant rec = row.instant("received_at");
        Instant can = row.instant("cancelled_at");
        return new Header(row.uuid("id"), row.uuid("from_branch_id"),
                row.text("from_name"), row.uuid("to_branch_id"), row.text("to_name"),
                row.text("doc_no"), row.day("doc_date"), row.text("status"), row.text("notes"),
                row.uuid("indent_id"), row.instant("dispatched_at"),
                rec, can, row.text("cancel_reason"),
                row.count("version"), row.count("lines"));
    }
}
