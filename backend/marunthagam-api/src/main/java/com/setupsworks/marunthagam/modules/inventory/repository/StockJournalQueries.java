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

/** The stock journal's two tables. Stock itself moves through {@link StockLedger}'s ledger writer. */
@Repository
public class StockJournalQueries {

    public record Header(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, String notes, String status,
            Instant reversedAt, String reverseReason, long version) {
    }

    public record Line(UUID id, String side, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, LocalDate expiry,
            BigDecimal mrp, BigDecimal unitCost, BigDecimal qty) {
    }

    private static final String HEADER = """
            select j.id, j.branch_id, b.name as branch_name, j.doc_no, j.doc_date, j.notes, j.status, j.reversed_at, j.reverse_reason, j.version
              from stock_journal j join branch b on b.id = j.branch_id where j.tenant_id = :t""";

    private final NativeSql db;

    StockJournalQueries(NativeSql db) {
        this.db = db;
    }

    public Optional<Header> find(UUID tenantId, UUID id) {
        return db.list(HEADER + " and j.id = :id",
                SqlValues.of("t", tenantId).and("id", id), StockJournalQueries::header).stream().findFirst();
    }

    public Optional<Header> findByKey(UUID tenantId, UUID key) {
        return db.list(HEADER + " and j.idempotency_key = :key", SqlValues.of("t", tenantId).and("key", key),
                StockJournalQueries::header).stream().findFirst();
    }

    public long count(UUID tenantId, String like) {
        return db.count("select count(*) from stock_journal j where j.tenant_id = :t" + where(like), 
                SqlValues.of("t", tenantId).and("like", like));
    }

    public List<Header> page(UUID tenantId, String like, long offset, int size) {
        return db.list(HEADER + where(like) + " order by j.doc_date desc, j.created_at desc, j.id desc offset :offset limit :size",
                SqlValues.of("t", tenantId).and("like", like).and("offset", offset).and("size", size),
                StockJournalQueries::header);
    }

    public List<Line> lines(UUID tenantId, UUID journalId) {
        return db.list("""
                select l.id, l.side, l.line_no, l.item_id, i.name as item_name, l.batch_id, l.batch_no, l.expiry_date, l.mrp, l.unit_cost, l.qty
                  from stock_journal_line l join item i on i.id = l.item_id
                 where l.tenant_id = :t and l.journal_id = :j order by l.side desc, l.line_no""",
                SqlValues.of("t", tenantId).and("j", journalId),
                row -> new Line(row.uuid("id"), row.text("side"), row.number("line_no"),
                        row.uuid("item_id"), row.text("item_name"), row.uuid("batch_id"),
                        row.text("batch_no"), row.day("expiry_date"), row.decimal("mrp"),
                        row.decimal("unit_cost"), row.decimal("qty")));
    }

    private static String where(String like) {
        return like == null ? "" : " and lower(j.doc_no) like :like escape '!'";
    }

    private static Header header(SqlRow row) {
        Instant reversed = row.instant("reversed_at");
        return new Header(row.uuid("id"), row.uuid("branch_id"), row.text("branch_name"),
                row.text("doc_no"), row.day("doc_date"), row.text("notes"), row.text("status"),
                reversed, row.text("reverse_reason"), row.count("version"));
    }
}
