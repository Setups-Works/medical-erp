package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** GRN check-ins and their scans (WHS-19): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class GrnCheckStore {

    public record Check(UUID id, UUID branchId, UUID receiptId, String receiptNo, String receiptStatus,
            String supplierName, String status, Instant startedAt, Instant completedAt, String completedByName,
            long version) {
    }

    public record Scan(UUID id, UUID itemId, String itemCode, String itemName, String batchNo, BigDecimal qty,
            UUID rackId, String rackCode, UUID scannedBy, String scannedByName, Instant scannedAt) {
    }

    public record ItemRef(UUID id, String code, String name) {
    }

    public record RackRef(UUID id, String code, String name) {
    }

    private static final String SELECT = """
            select k.id, k.branch_id, k.receipt_id, g.doc_no as receipt_no, g.status as receipt_status,
                   p.name as supplier_name, k.status, k.started_at, k.completed_at, u.full_name as completed_by_name,
                   k.version
              from grn_check k
              join goods_receipt g on g.id = k.receipt_id and g.tenant_id = k.tenant_id
              join party p on p.id = g.party_id and p.tenant_id = g.tenant_id
              left join app_user u on u.id = k.completed_by
             where k.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    GrnCheckStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Check> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and k.id = :id" + (forUpdate ? " for update of k" : ""),
                tenant(tenantId).addValue("id", id), GrnCheckStore::check).stream().findFirst();
    }

    public Optional<Check> findByReceipt(UUID tenantId, UUID receiptId) {
        return jdbc.query(SELECT + " and k.receipt_id = :receiptId", tenant(tenantId).addValue("receiptId", receiptId),
                GrnCheckStore::check).stream().findFirst();
    }

    /** Newest first. {@code status} may be null for every check. */
    public List<Check> list(UUID tenantId, String status, int limit) {
        return jdbc.query(SELECT + (status == null ? "" : " and k.status = :status")
                + " order by k.started_at desc, k.id desc limit :limit",
                tenant(tenantId).addValue("status", status).addValue("limit", limit), GrnCheckStore::check);
    }

    public UUID insert(UUID tenantId, UUID branchId, UUID receiptId, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into grn_check (id, tenant_id, branch_id, receipt_id, status, started_at, created_at,
                                       created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :receiptId, 'OPEN', :now, :now, :userId, :now, :userId)""",
                tenant(tenantId).addValue("id", id).addValue("branchId", branchId).addValue("receiptId", receiptId)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    public List<Scan> scans(UUID tenantId, UUID checkId) {
        return jdbc.query("""
                select s.id, s.item_id, i.code as item_code, i.name as item_name, s.batch_no, s.qty, s.rack_id,
                       r.code as rack_code, s.scanned_by, u.full_name as scanned_by_name, s.scanned_at
                  from grn_check_scan s
                  join item i on i.id = s.item_id and i.tenant_id = s.tenant_id
                  join rack r on r.id = s.rack_id and r.tenant_id = s.tenant_id
                  left join app_user u on u.id = s.scanned_by
                 where s.tenant_id = :tenantId and s.check_id = :checkId order by s.scanned_at, s.id""",
                tenant(tenantId).addValue("checkId", checkId),
                (rs, n) -> new Scan(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getString("item_code"), rs.getString("item_name"), rs.getString("batch_no"),
                        rs.getBigDecimal("qty"), rs.getObject("rack_id", UUID.class), rs.getString("rack_code"),
                        rs.getObject("scanned_by", UUID.class), rs.getString("scanned_by_name"),
                        rs.getTimestamp("scanned_at").toInstant()));
    }

    public UUID insertScan(UUID tenantId, UUID branchId, UUID checkId, UUID itemId, String batchNo, BigDecimal qty,
            UUID rackId, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into grn_check_scan (id, tenant_id, branch_id, check_id, item_id, batch_no, qty, rack_id,
                                            scanned_by, scanned_at, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :checkId, :itemId, :batchNo, :qty, :rackId, :userId, :now, :now,
                        :userId, :now, :userId)""",
                tenant(tenantId).addValue("id", id).addValue("branchId", branchId).addValue("checkId", checkId)
                        .addValue("itemId", itemId).addValue("batchNo", batchNo).addValue("qty", qty)
                        .addValue("rackId", rackId).addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    public Optional<Scan> findScan(UUID tenantId, UUID checkId, UUID scanId) {
        return scans(tenantId, checkId).stream().filter(s -> s.id().equals(scanId)).findFirst();
    }

    public void deleteScan(UUID tenantId, UUID scanId) {
        jdbc.update("delete from grn_check_scan where tenant_id = :tenantId and id = :id",
                tenant(tenantId).addValue("id", scanId));
    }

    public void touch(UUID tenantId, UUID checkId, UUID userId, Instant now) {
        jdbc.update("""
                update grn_check set updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", checkId).addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void markCompleted(UUID tenantId, UUID checkId, UUID userId, Instant now) {
        jdbc.update("""
                update grn_check set status = 'COMPLETED', completed_at = :now, completed_by = :userId,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", checkId).addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** A medicine of the tenant found by one of its barcodes, or by its own code (a scanner may read either). */
    public Optional<ItemRef> itemByCode(UUID tenantId, String code) {
        return jdbc.query("""
                select i.id, i.code, i.name from item i
                 where i.tenant_id = :tenantId
                   and (i.code = :code or exists (select 1 from barcode b where b.tenant_id = i.tenant_id
                                                    and b.item_id = i.id and b.code = :code))
                 limit 1""", tenant(tenantId).addValue("code", code),
                (rs, n) -> new ItemRef(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name")))
                .stream().findFirst();
    }

    /** A rack by its code at a branch (codes are stored upper-case), with whether it is active. */
    public Optional<RackRef> activeRackByCode(UUID tenantId, UUID branchId, String code) {
        return jdbc.query("""
                select id, code, name from rack
                 where tenant_id = :tenantId and branch_id = :branchId and code = :code and is_active""",
                tenant(tenantId).addValue("branchId", branchId).addValue("code", code),
                (rs, n) -> new RackRef(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name")))
                .stream().findFirst();
    }

    /** The active racks of a branch, for the rack picker. */
    public List<RackRef> activeRacks(UUID tenantId, UUID branchId) {
        return jdbc.query("""
                select id, code, name from rack
                 where tenant_id = :tenantId and branch_id = :branchId and is_active order by code""",
                tenant(tenantId).addValue("branchId", branchId),
                (rs, n) -> new RackRef(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name")));
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static Check check(ResultSet rs, int n) throws SQLException {
        Timestamp done = rs.getTimestamp("completed_at");
        return new Check(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getObject("receipt_id", UUID.class), rs.getString("receipt_no"), rs.getString("receipt_status"),
                rs.getString("supplier_name"), rs.getString("status"), rs.getTimestamp("started_at").toInstant(),
                done == null ? null : done.toInstant(), rs.getString("completed_by_name"), rs.getLong("version"));
    }
}
