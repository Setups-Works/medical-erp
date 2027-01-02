package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.common.persistence.SqlValues;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatus;

import org.springframework.stereotype.Repository;

/** Blocked and recalled batches (INV-20). */
@Repository
public class BatchRecallQueries {

    public record Row(UUID id, String itemCode, String itemName, String branchName, String batchNo,
            LocalDate expiryDate, BigDecimal mrp, BigDecimal qty, String status, String reason) {
    }

    public record Totals(long batchCount, BigDecimal qty) {
    }

    private static final String FROM = """
              from batch b
              join item i on i.tenant_id = b.tenant_id and i.id = b.item_id
              join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
              left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
             where b.tenant_id = :tenantId and b.status <> 'ACTIVE'""";

    private final NativeSql db;

    BatchRecallQueries(NativeSql db) {
        this.db = db;
    }

    public Totals totals(UUID tenantId, BatchStatus status, UUID branchId, String search) {
        return db.one("select count(*) as n, coalesce(sum(s.qty), 0) as qty" + FROM
                + filters(status, branchId, search), params(tenantId, status, branchId, search),
                row -> new Totals(row.count("n"), row.decimal("qty")));
    }

    /** Recalled before blocked, then medicine, batch number, expiry date and branch, so one batch stays together. */
    public List<Row> page(UUID tenantId, BatchStatus status, UUID branchId, String search, int offset, int limit) {
        return db.list("""
                select b.id, i.code as item_code, i.name as item_name, br.name as branch_name, b.batch_no,
                       b.expiry_date, b.mrp, coalesce(s.qty, 0) as qty, b.status, b.block_reason"""
                + "\n" + FROM + filters(status, branchId, search)
                + " order by (b.status = 'RECALLED') desc, lower(i.name), b.batch_no, b.expiry_date, br.name, b.id"
                + " offset :offset limit :limit",
                params(tenantId, status, branchId, search).and("offset", offset).and("limit", limit),
                row -> new Row(row.uuid("id"), row.text("item_code"),
                        row.text("item_name"), row.text("branch_name"), row.text("batch_no"),
                        row.day("expiry_date"), row.decimal("mrp"),
                        row.decimal("qty"), row.text("status"), row.text("block_reason")));
    }

    private static String filters(BatchStatus status, UUID branchId, String search) {
        return (status == null ? "" : " and b.status = :status")
                + (branchId == null ? "" : " and b.branch_id = :branchId")
                + (search == null ? "" : " and (lower(i.name) like :pattern escape '!' or lower(i.code) like :pattern "
                        + "escape '!' or lower(b.batch_no) like :pattern escape '!')");
    }

    private static SqlValues params(UUID tenantId, BatchStatus status, UUID branchId, String search) {
        SqlValues p = SqlValues.of("tenantId", tenantId).and("branchId", branchId)
                .and("status", status == null ? null : status.name());
        if (search != null) {
            p.and("pattern", SearchText.contains(search));
        }
        return p;
    }
}
