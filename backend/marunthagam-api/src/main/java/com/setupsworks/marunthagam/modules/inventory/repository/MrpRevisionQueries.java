package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.function.Function;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlRow;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** MRP revisions (INV-19) with their names, and the batch rows a revision reaches. */
@Repository
public class MrpRevisionQueries {

    /** {@code batchNo} and {@code expiry} are null for every batch of the medicine. */
    public record Revision(UUID id, UUID itemId, String itemName, String batchNo, LocalDate expiry, BigDecimal newMrp, BigDecimal newPtr,
            BigDecimal newPts, LocalDate effectiveFrom, String reason, String status, Instant appliedAt, Instant createdAt, String createdByName) {
    }

    public record Row(UUID batchId, UUID branchId, String branchName, String batchNo, LocalDate expiry, BigDecimal mrp, BigDecimal ptr,
            BigDecimal pts, BigDecimal sellingRate, BigDecimal qty) {
    }

    public record Line(UUID revisionId, UUID batchId, String branchName, String batchNo, BigDecimal oldMrp, BigDecimal newMrp, BigDecimal oldPtr,
            BigDecimal newPtr, BigDecimal qty, boolean changed) {
    }

    /** A price a batch came in at ({@code oldMrp} null) or was changed to. */
    public record Price(Instant at, String batchNo, String branchName, BigDecimal oldMrp, BigDecimal mrp, String reason) {
    }

    private static final String SELECT = """
            select r.id, r.item_id, i.name as item_name, r.batch_no, r.expiry_date, r.new_mrp, r.new_ptr, r.new_pts, r.effective_from,
                   r.reason, r.status, r.applied_at, r.created_at, u.full_name
              from mrp_revision r
              join item i on i.id = r.item_id and i.tenant_id = r.tenant_id
              left join app_user u on u.id = r.created_by and u.tenant_id = r.tenant_id
             where r.tenant_id = :t""";

    private static final Function<SqlRow, Revision> REVISION = row -> new Revision(row.uuid("id"), row.uuid("item_id"), row.text("item_name"), row.text("batch_no"),
                row.day("expiry_date"), row.decimal("new_mrp"), row.decimal("new_ptr"), row.decimal("new_pts"),
                row.day("effective_from"), row.text("reason"), row.text("status"), row.instant("applied_at"),
                row.instant("created_at"), row.text("full_name"));

    private final NativeSql db;

    MrpRevisionQueries(NativeSql db) {
        this.db = db;
    }

    private static SqlValues p(UUID tenantId) {
        return SqlValues.of("t", tenantId);
    }

    public Optional<Revision> find(UUID tenantId, UUID id) {
        return db.list(SELECT + " and r.id = :id", p(tenantId).and("id", id), REVISION).stream().findFirst();
    }

    public List<Revision> ofItem(UUID tenantId, UUID itemId, int limit) {
        return db.list(SELECT + " and r.item_id = :item order by r.created_at desc, r.id desc limit :limit",
                p(tenantId).and("item", itemId).and("limit", limit), REVISION);
    }

    /**
     * The batch rows a revision reaches, locked in id order. Every batch: those above the new MRP. One batch: every row of it
     * at another MRP. Rows without stock are included, so stock returned later has the right price.
     */
    public List<Row> reached(UUID tenantId, UUID itemId, String batchNo, LocalDate expiry, BigDecimal newMrp) {
        return db.list("""
                select b.id, b.branch_id, br.name as branch_name, b.batch_no, b.expiry_date, b.mrp, b.ptr, b.pts, b.selling_rate,
                       coalesce((select s.qty from stock_balance s where s.tenant_id = b.tenant_id and s.batch_id = b.id), 0) as qty
                  from batch b join branch br on br.id = b.branch_id and br.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.item_id = :item and """
                + (batchNo == null ? " b.mrp > :mrp" : " b.batch_no = :batchNo and b.expiry_date = :expiry and b.mrp <> :mrp")
                + " order by b.id for update of b",
                p(tenantId).and("item", itemId).and("mrp", newMrp).and("batchNo", batchNo).and("expiry", expiry),
                row -> new Row(row.uuid("id"), row.uuid("branch_id"), row.text("branch_name"), row.text("batch_no"),
                        row.day("expiry_date"), row.decimal("mrp"), row.decimal("ptr"), row.decimal("pts"),
                        row.decimal("selling_rate"), row.decimal("qty")));
    }

    /** Whether the branch already has this batch at the new MRP: a batch row is unique by number, expiry and MRP. */
    public boolean taken(UUID tenantId, UUID itemId, Row r, BigDecimal newMrp) {
        return db.test("""
                select exists (select 1 from batch where tenant_id = :t and branch_id = :branch and item_id = :item and batch_no = :no
                                  and expiry_date = :expiry and mrp = :mrp)""",
                p(tenantId).and("branch", r.branchId()).and("item", itemId).and("no", r.batchNo()).and("expiry", r.expiry())
                        .and("mrp", newMrp));
    }

    public List<Line> lines(UUID tenantId, Collection<UUID> revisions) {
        if (revisions.isEmpty()) {
            return List.of();
        }
        return db.list("""
                select l.revision_id, l.batch_id, br.name as branch_name, l.batch_no, l.old_mrp, l.new_mrp, l.old_ptr, l.new_ptr, l.qty_on_hand, l.changed
                  from mrp_revision_line l join branch br on br.id = l.branch_id and br.tenant_id = l.tenant_id
                 where l.tenant_id = :t and l.revision_id in (:ids) order by lower(br.name), l.batch_no, l.id""", p(tenantId).and("ids", revisions),
                row -> new Line(row.uuid(0), row.uuid(1), row.text(2), row.text(3), row.decimal(4),
                        row.decimal(5), row.decimal(6), row.decimal(7), row.decimal(8), row.flag(9)));
    }

    /** Every price the batches of a medicine have had: the MRP each came in at, and each change. Latest first. */
    public List<Price> prices(UUID tenantId, UUID itemId, int limit) {
        return db.list("""
                select * from (
                    select b.created_at as at, b.batch_no, br.name as branch_name, cast(null as numeric) as old_mrp,
                           coalesce((select l.old_mrp from mrp_revision_line l join mrp_revision r on r.id = l.revision_id and r.tenant_id = l.tenant_id
                                      where l.tenant_id = b.tenant_id and l.batch_id = b.id and l.changed order by r.applied_at, r.id limit 1), b.mrp) as mrp,
                           cast(null as varchar) as reason
                      from batch b join branch br on br.id = b.branch_id and br.tenant_id = b.tenant_id
                     where b.tenant_id = :t and b.item_id = :item
                    union all
                    select r.applied_at, l.batch_no, br.name, l.old_mrp, l.new_mrp, r.reason
                      from mrp_revision_line l
                      join mrp_revision r on r.id = l.revision_id and r.tenant_id = l.tenant_id
                      join branch br on br.id = l.branch_id and br.tenant_id = l.tenant_id
                     where l.tenant_id = :t and r.item_id = :item and l.changed) h
                 order by h.at desc, h.batch_no, h.branch_name limit :limit""", p(tenantId).and("item", itemId).and("limit", limit),
                row -> new Price(row.instant("at"), row.text("batch_no"), row.text("branch_name"), row.decimal("old_mrp"),
                        row.decimal("mrp"), row.text("reason")));
    }
}
