package com.setupsworks.marunthagam.modules.inventory.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.function.Function;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlRow;
import com.setupsworks.marunthagam.common.persistence.SqlValues;
import com.setupsworks.marunthagam.modules.inventory.api.WriteOffs;

import org.springframework.stereotype.Repository;

/** Approved stock adjustments with the lines that took stock out, for the destruction register. */
@Repository
public class WriteOffQueries {

    public record Row(UUID id, String docNo, UUID branchId, String branchName, String reason, String reasonLabel, Instant decidedAt,
            WriteOffs.Line line) {
    }

    private static final String SELECT = """
            select a.id, a.doc_no, a.branch_id, b.name as branch_name, a.reason_code, r.label, a.decided_at, l.id as line_id, l.line_no, l.batch_id, l.item_id, l.item_name, l.batch_no, bt.expiry_date, -l.qty_change as qty
              from stock_adjustment a
              join branch b on b.id = a.branch_id and b.tenant_id = a.tenant_id
              join stock_adjustment_reason r on r.code = a.reason_code
              join stock_adjustment_line l on l.adjustment_id = a.id and l.tenant_id = a.tenant_id and l.qty_change < 0
              left join batch bt on bt.id = l.batch_id and bt.tenant_id = l.tenant_id
             where a.tenant_id = :tenantId and a.status = 'APPROVED'""";

    private static final Function<SqlRow, Row> ROW = row -> new Row(row.uuid("id"), row.text("doc_no"), row.uuid("branch_id"),
            row.text("branch_name"), row.text("reason_code"), row.text("label"), row.instant("decided_at"),
            new WriteOffs.Line(row.uuid("line_id"), row.number("line_no"), row.uuid("batch_id"), row.uuid("item_id"), row.text("item_name"),
                    row.text("batch_no"), row.day("expiry_date"), row.decimal("qty")));

    private final NativeSql db;

    WriteOffQueries(NativeSql db) {
        this.db = db;
    }

    /** The newest adjustments first, at most {@code limit} adjustments (not lines). */
    public List<Row> approved(UUID tenantId, Collection<String> reasons, Collection<UUID> branches, String search, int limit) {
        SqlValues p = SqlValues.of("tenantId", tenantId).and("reasons", reasons).and("branches", branches).and("n", limit);
        String where = " and a.reason_code in (:reasons) and a.branch_id in (:branches)";
        if (search != null) {
            where += " and (lower(a.doc_no) like :like escape '\\' or lower(a.note) like :like escape '\\')";
            p.and("like", search);
        }
        return db.list(SELECT + where + "\n" + """
                 and a.id in (select x.id from stock_adjustment x
                               where x.tenant_id = :tenantId and x.status = 'APPROVED' and x.reason_code in (:reasons)
                                 and x.branch_id in (:branches) order by x.decided_at desc limit :n)
                 order by a.decided_at desc, l.line_no""", p, ROW);
    }

    public List<Row> find(UUID tenantId, UUID adjustmentId) {
        return db.list(SELECT + " and a.id = :id order by l.line_no", SqlValues.of("tenantId", tenantId).and("id", adjustmentId), ROW);
    }
}
