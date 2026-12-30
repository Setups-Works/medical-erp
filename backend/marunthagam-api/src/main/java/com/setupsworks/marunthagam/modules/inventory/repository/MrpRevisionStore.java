package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.inventory.domain.MrpChange;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** MRP revisions (INV-19) and the batch rows they change. Plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class MrpRevisionStore {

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

    private static final RowMapper<Revision> REVISION = (rs, n) -> {
        Timestamp applied = rs.getTimestamp("applied_at");
        return new Revision(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class), rs.getString("item_name"), rs.getString("batch_no"),
                rs.getObject("expiry_date", LocalDate.class), rs.getBigDecimal("new_mrp"), rs.getBigDecimal("new_ptr"), rs.getBigDecimal("new_pts"),
                rs.getObject("effective_from", LocalDate.class), rs.getString("reason"), rs.getString("status"), applied == null ? null : applied.toInstant(),
                rs.getTimestamp("created_at").toInstant(), rs.getString("full_name"));
    };

    private final NamedParameterJdbcTemplate jdbc;

    MrpRevisionStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource p(UUID tenantId) {
        return new MapSqlParameterSource("t", tenantId);
    }

    public void insert(UUID tenantId, UUID id, UUID itemId, String batchNo, LocalDate expiry, BigDecimal mrp, BigDecimal ptr, BigDecimal pts,
            LocalDate from, String reason, UUID by, Instant at) {
        jdbc.update("""
                insert into mrp_revision (id, tenant_id, item_id, batch_no, expiry_date, new_mrp, new_ptr, new_pts, effective_from, reason,
                                          created_at, created_by, updated_at, updated_by)
                values (:id, :t, :item, :batchNo, :expiry, :mrp, :ptr, :pts, :from, :reason, :at, :by, :at, :by)""",
                p(tenantId).addValue("id", id).addValue("item", itemId).addValue("batchNo", batchNo).addValue("expiry", expiry, Types.DATE)
                        .addValue("mrp", mrp).addValue("ptr", ptr, Types.NUMERIC).addValue("pts", pts, Types.NUMERIC).addValue("from", from)
                        .addValue("reason", reason).addValue("at", Timestamp.from(at)).addValue("by", by, Types.OTHER));
    }

    public Optional<Revision> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and r.id = :id" + (forUpdate ? " for update of r" : ""), p(tenantId).addValue("id", id), REVISION).stream().findFirst();
    }

    public List<Revision> ofItem(UUID tenantId, UUID itemId, int limit) {
        return jdbc.query(SELECT + " and r.item_id = :item order by r.created_at desc, r.id desc limit :limit",
                p(tenantId).addValue("item", itemId).addValue("limit", limit), REVISION);
    }

    /** Oldest date first, so a later price wins when two fell due while the server was down. */
    public List<UUID> due(UUID tenantId, LocalDate today) {
        return jdbc.queryForList("select id from mrp_revision where tenant_id = :t and status = 'SCHEDULED' and effective_from <= :today order by effective_from, created_at",
                p(tenantId).addValue("today", today), UUID.class);
    }

    public void setStatus(UUID tenantId, UUID id, String status, Instant appliedAt, UUID by, Instant at) {
        jdbc.update("update mrp_revision set status = :status, applied_at = :applied, updated_at = :at, updated_by = :by where tenant_id = :t and id = :id",
                p(tenantId).addValue("id", id).addValue("status", status).addValue("applied", appliedAt == null ? null : Timestamp.from(appliedAt), Types.TIMESTAMP)
                        .addValue("at", Timestamp.from(at)).addValue("by", by, Types.OTHER));
    }

    /**
     * The batch rows a revision reaches, locked in id order when {@code lock}. Every batch: those above the new MRP. One batch: every row of it
     * at another MRP. Rows without stock are included, so stock returned later has the right price.
     */
    public List<Row> reached(UUID tenantId, UUID itemId, String batchNo, LocalDate expiry, BigDecimal newMrp, boolean lock) {
        return jdbc.query("""
                select b.id, b.branch_id, br.name as branch_name, b.batch_no, b.expiry_date, b.mrp, b.ptr, b.pts, b.selling_rate,
                       coalesce((select s.qty from stock_balance s where s.tenant_id = b.tenant_id and s.batch_id = b.id), 0) as qty
                  from batch b join branch br on br.id = b.branch_id and br.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.item_id = :item and """
                + (batchNo == null ? " b.mrp > :mrp" : " b.batch_no = :batchNo and b.expiry_date = :expiry and b.mrp <> :mrp")
                + " order by b.id" + (lock ? " for update of b" : ""),
                p(tenantId).addValue("item", itemId).addValue("mrp", newMrp).addValue("batchNo", batchNo).addValue("expiry", expiry, Types.DATE),
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("batch_no"),
                        rs.getObject("expiry_date", LocalDate.class), rs.getBigDecimal("mrp"), rs.getBigDecimal("ptr"), rs.getBigDecimal("pts"),
                        rs.getBigDecimal("selling_rate"), rs.getBigDecimal("qty")));
    }

    /** Whether the branch already has this batch at the new MRP: a batch row is unique by number, expiry and MRP. */
    public boolean taken(UUID tenantId, UUID itemId, Row r, BigDecimal newMrp) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from batch where tenant_id = :t and branch_id = :branch and item_id = :item and batch_no = :no
                                  and expiry_date = :expiry and mrp = :mrp)""",
                p(tenantId).addValue("branch", r.branchId()).addValue("item", itemId).addValue("no", r.batchNo()).addValue("expiry", r.expiry())
                        .addValue("mrp", newMrp), Boolean.class));
    }

    /** One batch row: its prices when {@code changed}, and always the line that records it. */
    public void apply(UUID tenantId, UUID revisionId, Row r, MrpChange c, boolean changed, UUID by, Instant at) {
        MapSqlParameterSource v = p(tenantId).addValue("id", Uuids.v7()).addValue("revision", revisionId).addValue("batch", r.batchId())
                .addValue("branch", r.branchId()).addValue("no", r.batchNo()).addValue("oldMrp", r.mrp()).addValue("oldPtr", r.ptr(), Types.NUMERIC)
                .addValue("oldPts", r.pts(), Types.NUMERIC).addValue("oldRate", r.sellingRate(), Types.NUMERIC).addValue("mrp", c.mrp())
                .addValue("ptr", c.ptr(), Types.NUMERIC).addValue("pts", c.pts(), Types.NUMERIC).addValue("rate", c.sellingRate(), Types.NUMERIC)
                .addValue("qty", r.qty()).addValue("changed", changed).addValue("at", Timestamp.from(at)).addValue("by", by, Types.OTHER);
        if (changed) {
            jdbc.update("""
                    update batch set mrp = :mrp, ptr = :ptr, pts = :pts, selling_rate = :rate, updated_at = :at, updated_by = :by, version = version + 1
                     where tenant_id = :t and id = :batch""", v);
        }
        jdbc.update("""
                insert into mrp_revision_line (id, tenant_id, revision_id, batch_id, branch_id, batch_no, old_mrp, old_ptr, old_pts, old_selling_rate,
                                               new_mrp, new_ptr, new_pts, new_selling_rate, qty_on_hand, changed)
                values (:id, :t, :revision, :batch, :branch, :no, :oldMrp, :oldPtr, :oldPts, :oldRate, :mrp, :ptr, :pts, :rate, :qty, :changed)""", v);
    }

    public List<Line> lines(UUID tenantId, Collection<UUID> revisions) {
        if (revisions.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                select l.revision_id, l.batch_id, br.name, l.batch_no, l.old_mrp, l.new_mrp, l.old_ptr, l.new_ptr, l.qty_on_hand, l.changed
                  from mrp_revision_line l join branch br on br.id = l.branch_id and br.tenant_id = l.tenant_id
                 where l.tenant_id = :t and l.revision_id in (:ids) order by lower(br.name), l.batch_no, l.id""", p(tenantId).addValue("ids", revisions),
                (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5),
                        rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getBoolean(10)));
    }

    /** Every price the batches of a medicine have had: the MRP each came in at, and each change. Latest first. */
    public List<Price> prices(UUID tenantId, UUID itemId, int limit) {
        return jdbc.query("""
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
                 order by h.at desc, h.batch_no, h.branch_name limit :limit""", p(tenantId).addValue("item", itemId).addValue("limit", limit),
                (rs, n) -> new Price(rs.getTimestamp("at").toInstant(), rs.getString("batch_no"), rs.getString("branch_name"), rs.getBigDecimal("old_mrp"),
                        rs.getBigDecimal("mrp"), rs.getString("reason")));
    }
}
