package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Dispatch checks and their scans (WHS-19): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class DispatchCheckStore {

    public record Check(UUID id, UUID branchId, UUID challanId, String challanNo, String challanStatus,
            String customerName, String status, Instant startedAt, Instant completedAt, String completedByName,
            long version) {
    }

    public record Scan(UUID id, UUID itemId, String itemCode, String itemName, String batchNo, BigDecimal qty,
            UUID scannedBy, String scannedByName, Instant scannedAt) {
    }

    public record ItemRef(UUID id, String code, String name) {
    }

    private static final String SELECT = """
            select k.id, k.branch_id, k.challan_id, c.doc_no as challan_no, c.status as challan_status,
                   p.name as customer_name, k.status, k.started_at, k.completed_at, u.full_name as completed_by_name,
                   k.version
              from dispatch_check k
              join delivery_challan c on c.id = k.challan_id and c.tenant_id = k.tenant_id
              join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
              left join app_user u on u.id = k.completed_by
             where k.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    DispatchCheckStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Check> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and k.id = :id" + (forUpdate ? " for update of k" : ""),
                tenant(tenantId).addValue("id", id), DispatchCheckStore::check).stream().findFirst();
    }

    public Optional<Check> findByChallan(UUID tenantId, UUID challanId) {
        return jdbc.query(SELECT + " and k.challan_id = :challanId", tenant(tenantId).addValue("challanId", challanId),
                DispatchCheckStore::check).stream().findFirst();
    }

    /** Newest first. {@code status} may be null for every check. */
    public List<Check> list(UUID tenantId, String status, int limit) {
        return jdbc.query(SELECT + (status == null ? "" : " and k.status = :status")
                + " order by k.started_at desc, k.id desc limit :limit",
                tenant(tenantId).addValue("status", status).addValue("limit", limit), DispatchCheckStore::check);
    }

    public UUID insert(UUID tenantId, UUID branchId, UUID challanId, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        Timestamp t = Timestamp.from(now);
        jdbc.update("""
                insert into dispatch_check (id, tenant_id, branch_id, challan_id, status, started_at, created_at,
                                            created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :challanId, 'OPEN', :now, :now, :userId, :now, :userId)""",
                tenant(tenantId).addValue("id", id).addValue("branchId", branchId).addValue("challanId", challanId)
                        .addValue("now", t).addValue("userId", userId));
        return id;
    }

    public List<Scan> scans(UUID tenantId, UUID checkId) {
        return jdbc.query("""
                select s.id, s.item_id, i.code as item_code, i.name as item_name, s.batch_no, s.qty, s.scanned_by,
                       u.full_name as scanned_by_name, s.scanned_at
                  from dispatch_check_scan s
                  join item i on i.id = s.item_id and i.tenant_id = s.tenant_id
                  left join app_user u on u.id = s.scanned_by
                 where s.tenant_id = :tenantId and s.check_id = :checkId order by s.scanned_at, s.id""",
                tenant(tenantId).addValue("checkId", checkId),
                (rs, n) -> new Scan(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getString("item_code"), rs.getString("item_name"), rs.getString("batch_no"),
                        rs.getBigDecimal("qty"), rs.getObject("scanned_by", UUID.class),
                        rs.getString("scanned_by_name"), rs.getTimestamp("scanned_at").toInstant()));
    }

    public UUID insertScan(UUID tenantId, UUID checkId, UUID itemId, String batchNo, BigDecimal qty, UUID userId,
            Instant now) {
        UUID id = Uuids.v7();
        Timestamp t = Timestamp.from(now);
        jdbc.update("""
                insert into dispatch_check_scan (id, tenant_id, check_id, item_id, batch_no, qty, scanned_by,
                                                 scanned_at, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :checkId, :itemId, :batchNo, :qty, :userId, :now, :now, :userId, :now, :userId)""",
                tenant(tenantId).addValue("id", id).addValue("checkId", checkId).addValue("itemId", itemId)
                        .addValue("batchNo", batchNo).addValue("qty", qty).addValue("now", t).addValue("userId", userId));
        return id;
    }

    public Optional<Scan> findScan(UUID tenantId, UUID checkId, UUID scanId) {
        return scans(tenantId, checkId).stream().filter(s -> s.id().equals(scanId)).findFirst();
    }

    public void deleteScan(UUID tenantId, UUID scanId) {
        jdbc.update("delete from dispatch_check_scan where tenant_id = :tenantId and id = :id",
                tenant(tenantId).addValue("id", scanId));
    }

    public void touch(UUID tenantId, UUID checkId, UUID userId, Instant now) {
        jdbc.update("""
                update dispatch_check set updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", checkId).addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void markCompleted(UUID tenantId, UUID checkId, UUID userId, Instant now) {
        jdbc.update("""
                update dispatch_check set status = 'COMPLETED', completed_at = :now, completed_by = :userId,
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

    /** True when the branch holds a batch of this medicine with this number (a typo is caught before it is saved). */
    public boolean batchExists(UUID tenantId, UUID branchId, UUID itemId, String batchNo) {
        Boolean found = jdbc.queryForObject("""
                select exists (select 1 from batch where tenant_id = :tenantId and branch_id = :branchId
                                  and item_id = :itemId and upper(batch_no) = upper(:batchNo))""",
                tenant(tenantId).addValue("branchId", branchId).addValue("itemId", itemId).addValue("batchNo", batchNo),
                Boolean.class);
        return Boolean.TRUE.equals(found);
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static Check check(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Timestamp done = rs.getTimestamp("completed_at");
        return new Check(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getObject("challan_id", UUID.class), rs.getString("challan_no"), rs.getString("challan_status"),
                rs.getString("customer_name"), rs.getString("status"), rs.getTimestamp("started_at").toInstant(),
                done == null ? null : done.toInstant(), rs.getString("completed_by_name"), rs.getLong("version"));
    }
}
