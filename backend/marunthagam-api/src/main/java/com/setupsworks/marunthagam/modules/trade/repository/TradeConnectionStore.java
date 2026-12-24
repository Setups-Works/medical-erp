package com.setupsworks.marunthagam.modules.trade.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code trade_connection}: the link two businesses agreed to. RLS shows a row to those two only. */
@Repository
public class TradeConnectionStore {

    private static final String SELECT = "select * from trade_connection where ";

    private final NamedParameterJdbcTemplate jdbc;

    TradeConnectionStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code distributorId} owns the row; {@code retailerId}, {@code supplierId} and the name are null until joined. */
    public record Row(UUID id, UUID distributorId, UUID branchId, UUID customerId, String distributorName,
            boolean showStockQty, String status, Instant codeExpiresAt, UUID retailerId, String retailerName,
            UUID supplierId, Instant joinedAt, Instant endedAt, String endedBySide, long version) {

        public boolean active() {
            return "ACTIVE".equals(status);
        }
    }

    public void insert(UUID id, UUID tenantId, UUID branchId, UUID customerId, String distributorName,
            boolean showStockQty, String codeHash, Instant expiresAt, UUID userId, Instant now) {
        jdbc.update("""
                insert into trade_connection (id, tenant_id, branch_id, customer_id, distributor_name, show_stock_qty,
                                              code_hash, code_expires_at, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :branch, :customer, :name, :show, :hash, :expires, :now, :by, :now, :by)""",
                base(tenantId, userId, now).addValue("id", id).addValue("branch", branchId).addValue("customer", customerId)
                        .addValue("name", distributorName).addValue("show", showStockQty).addValue("hash", codeHash)
                        .addValue("expires", Timestamp.from(expiresAt)));
    }

    public List<Row> asDistributor(UUID tenantId) {
        return jdbc.query(SELECT + "tenant_id = :t order by (status = 'ENDED'), created_at desc, id",
                new MapSqlParameterSource("t", tenantId), TradeConnectionStore::row);
    }

    public List<Row> asRetailer(UUID tenantId) {
        return jdbc.query(SELECT + "retailer_tenant_id = :t order by (status = 'ENDED'), joined_at desc, id",
                new MapSqlParameterSource("t", tenantId), TradeConnectionStore::row);
    }

    /** Either side of the link. */
    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + "id = :id and (tenant_id = :t or retailer_tenant_id = :t)" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("t", tenantId).addValue("id", id), TradeConnectionStore::row).stream().findFirst();
    }

    /** Only with RLS bypassed: the code is what proves the retailer may see the invite. */
    public Optional<Row> lockByCode(String codeHash, Instant now) {
        return jdbc.query(SELECT + "code_hash = :hash and status = 'INVITED' and code_expires_at > :now for update",
                new MapSqlParameterSource("hash", codeHash).addValue("now", Timestamp.from(now)),
                TradeConnectionStore::row).stream().findFirst();
    }

    public boolean linked(UUID distributorId, UUID retailerId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from trade_connection
                                where tenant_id = :t and retailer_tenant_id = :r and status = 'ACTIVE')""",
                new MapSqlParameterSource("t", distributorId).addValue("r", retailerId), Boolean.class));
    }

    /** An open invite or live link of this customer. */
    public boolean customerBusy(UUID tenantId, UUID customerId, Instant now) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from trade_connection where tenant_id = :t and customer_id = :c
                                 and (status = 'ACTIVE' or (status = 'INVITED' and code_expires_at > :now)))""",
                new MapSqlParameterSource("t", tenantId).addValue("c", customerId).addValue("now", Timestamp.from(now)),
                Boolean.class));
    }

    public void join(UUID id, UUID retailerId, String retailerName, UUID supplierId, Instant now) {
        jdbc.update("""
                update trade_connection set status = 'ACTIVE', code_hash = null, code_expires_at = null,
                       retailer_tenant_id = :r, retailer_name = :name, supplier_id = :supplier, joined_at = :now,
                       updated_at = :now, version = version + 1 where id = :id""",
                new MapSqlParameterSource("id", id).addValue("r", retailerId).addValue("name", retailerName)
                        .addValue("supplier", supplierId).addValue("now", Timestamp.from(now)));
    }

    public void end(UUID id, String side, Instant now) {
        jdbc.update("""
                update trade_connection set status = 'ENDED', code_hash = null, code_expires_at = null, ended_at = :now,
                       ended_by_side = :side, updated_at = :now, version = version + 1 where id = :id""",
                new MapSqlParameterSource("id", id).addValue("side", side).addValue("now", Timestamp.from(now)));
    }

    public void showStock(UUID tenantId, UUID id, boolean showQty, UUID userId, Instant now) {
        jdbc.update("""
                update trade_connection set show_stock_qty = :show, updated_at = :now, updated_by = :by,
                       version = version + 1 where tenant_id = :t and id = :id""",
                base(tenantId, userId, now).addValue("id", id).addValue("show", showQty));
    }

    public int repointCustomer(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("update trade_connection set customer_id = :keep where tenant_id = :t and customer_id = :merged",
                new MapSqlParameterSource("t", tenantId).addValue("keep", keepId).addValue("merged", mergedId));
    }

    public int repointSupplier(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("update trade_connection set supplier_id = :keep where retailer_tenant_id = :t and supplier_id = :merged",
                new MapSqlParameterSource("t", tenantId).addValue("keep", keepId).addValue("merged", mergedId));
    }

    public long countParty(UUID tenantId, UUID partyId) {
        Long n = jdbc.queryForObject("""
                select count(*) from trade_connection
                 where (tenant_id = :t and customer_id = :p) or (retailer_tenant_id = :t and supplier_id = :p)""",
                new MapSqlParameterSource("t", tenantId).addValue("p", partyId), Long.class);
        return n == null ? 0 : n;
    }

    private static MapSqlParameterSource base(UUID tenantId, UUID userId, Instant now) {
        return new MapSqlParameterSource("t", tenantId).addValue("by", userId).addValue("now", Timestamp.from(now));
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getObject("branch_id", UUID.class), rs.getObject("customer_id", UUID.class),
                rs.getString("distributor_name"), rs.getBoolean("show_stock_qty"), rs.getString("status"),
                instant(rs, "code_expires_at"), rs.getObject("retailer_tenant_id", UUID.class),
                rs.getString("retailer_name"), rs.getObject("supplier_id", UUID.class), instant(rs, "joined_at"),
                instant(rs, "ended_at"), rs.getString("ended_by_side"), rs.getLong("version"));
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
