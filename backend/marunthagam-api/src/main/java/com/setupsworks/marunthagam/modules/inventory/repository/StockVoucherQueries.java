package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlRow;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** Stock inward / outward vouchers (IJX-01). Every statement names the tenant; stock moves only as ledger rows. */
@Repository
public class StockVoucherQueries {

    public record Header(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, String direction, String reasonCode,
            String partyName, String reference, String notes, String status, Instant createdAt, Instant reversedAt, String reverseReason,
            UUID idempotencyKey, long version, long lineCount) {
    }

    public record Line(UUID id, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, LocalDate expiry, BigDecimal mrp,
            BigDecimal unitCost, BigDecimal qty) {
    }

    public record Filter(String direction, String status, UUID branchId, String like) {
    }

    private final NativeSql db;

    StockVoucherQueries(NativeSql db) {
        this.db = db;
    }

    private static final String HEADER = """
            select v.id, v.branch_id, b.name as branch_name, v.doc_no, v.doc_date, v.direction, v.reason_code, v.party_name, v.reference, v.notes, v.status,
                   v.created_at, v.reversed_at, v.reverse_reason, v.idempotency_key, v.version,
                   (select count(*) from stock_voucher_line l where l.voucher_id = v.id) as lines
              from stock_voucher v join branch b on b.id = v.branch_id where v.tenant_id = :t""";

    public Optional<Header> find(UUID tenantId, UUID id) {
        return db.list(HEADER + " and v.id = :id", SqlValues.of("t", tenantId).and("id", id),
                StockVoucherQueries::header).stream().findFirst();
    }

    public Optional<Header> findByKey(UUID tenantId, UUID key) {
        return db.list(HEADER + " and v.idempotency_key = :key", SqlValues.of("t", tenantId).and("key", key), StockVoucherQueries::header).stream().findFirst();
    }

    private static String where(Filter f, SqlValues p) {
        StringBuilder w = new StringBuilder();
        if (f.direction() != null) {
            w.append(" and v.direction = :dir");
            p.and("dir", f.direction());
        }
        if (f.status() != null) {
            w.append(" and v.status = :status");
            p.and("status", f.status());
        }
        if (f.branchId() != null) {
            w.append(" and v.branch_id = :branch");
            p.and("branch", f.branchId());
        }
        if (f.like() != null) {
            w.append(" and (lower(v.doc_no) like :like escape '!' or lower(coalesce(v.party_name, '')) like :like escape '!' or lower(coalesce(v.reference, '')) like :like escape '!')");
            p.and("like", f.like());
        }
        return w.toString();
    }

    public long count(UUID tenantId, Filter f) {
        SqlValues p = SqlValues.of("t", tenantId);
        return db.count("select count(*) from stock_voucher v where v.tenant_id = :t" + where(f, p), p);
    }

    public List<Header> page(UUID tenantId, Filter f, int offset, int size) {
        SqlValues p = SqlValues.of("t", tenantId).and("offset", offset).and("size", size);
        return db.list(HEADER + where(f, p) + " order by v.doc_date desc, v.created_at desc, v.id desc offset :offset limit :size", p, StockVoucherQueries::header);
    }

    public List<Line> lines(UUID tenantId, UUID voucherId) {
        return db.list("""
                select l.id, l.line_no, l.item_id, i.name as item_name, l.batch_id, l.batch_no, l.expiry_date, l.mrp, l.unit_cost, l.qty
                  from stock_voucher_line l join item i on i.id = l.item_id
                 where l.tenant_id = :t and l.voucher_id = :v order by l.line_no""", SqlValues.of("t", tenantId).and("v", voucherId),
                row -> new Line(row.uuid("id"), row.number("line_no"), row.uuid("item_id"), row.text("item_name"),
                        row.uuid("batch_id"), row.text("batch_no"), row.day("expiry_date"), row.decimal("mrp"),
                        row.decimal("unit_cost"), row.decimal("qty")));
    }

    private static Header header(SqlRow row) {
        Instant rev = row.instant("reversed_at");
        return new Header(row.uuid("id"), row.uuid("branch_id"), row.text("branch_name"), row.text("doc_no"),
                row.day("doc_date"), row.text("direction"), row.text("reason_code"), row.text("party_name"), row.text("reference"),
                row.text("notes"), row.text("status"), row.instant("created_at"), rev,
                row.text("reverse_reason"), row.uuid("idempotency_key"), row.count("version"), row.count("lines"));
    }
}
