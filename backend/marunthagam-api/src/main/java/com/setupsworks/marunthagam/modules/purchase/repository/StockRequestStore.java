package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Customers' stock requests (CRM-11). Plain JDBC under RLS; every statement names the tenant. */
@Repository
public class StockRequestStore {

    public record Row(UUID id, UUID branchId, String branchName, UUID customerId, String customerName, UUID itemId, String itemName, BigDecimal qty, String note, String status, boolean shortBookFed,
            Instant notifiedAt, String notifyChannel, String notifyStatus, Instant closedAt, String closeReason, Instant createdAt, long version) {
    }

    private static final String SELECT = """
            select r.id, r.branch_id, b.name, r.customer_id, p.name, r.item_id, r.item_name, r.qty, r.note, r.status, r.short_book_fed, r.notified_at, r.notify_channel, r.notify_status, r.closed_at, r.close_reason,
                   r.created_at, r.version
              from stock_request r
              join branch b on b.id = r.branch_id
              join party p on p.id = r.customer_id and p.tenant_id = r.tenant_id
             where r.tenant_id = :tenantId """;

    private final NamedParameterJdbcTemplate jdbc;

    StockRequestStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp n = rs.getTimestamp(12);
        Timestamp c = rs.getTimestamp(15);
        return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7), rs.getBigDecimal(8), rs.getString(9),
                rs.getString(10), rs.getBoolean(11), n == null ? null : n.toInstant(), rs.getString(13), rs.getString(14), c == null ? null : c.toInstant(), rs.getString(16), rs.getTimestamp(17).toInstant(), rs.getLong(18));
    }

    private static String where(String status, UUID branchId, String like) {
        return " and r.branch_id in (:branches)" + (status != null ? " and r.status = :status" : "") + (branchId != null ? " and r.branch_id = :branchId" : "")
                + (like != null ? " and (lower(r.item_name) like :like escape '\\' or lower(p.name) like :like escape '\\')" : "");
    }

    private static MapSqlParameterSource params(UUID tenantId, java.util.Collection<UUID> branches, String status, UUID branchId, String like) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("branches", branches);
        if (status != null) {
            p.addValue("status", status);
        }
        if (branchId != null) {
            p.addValue("branchId", branchId);
        }
        if (like != null) {
            p.addValue("like", like);
        }
        return p;
    }

    public List<Row> list(UUID tenantId, java.util.Collection<UUID> branches, String status, UUID branchId, String like, int limit, int offset) {
        return jdbc.query(SELECT + where(status, branchId, like) + " order by case r.status when 'NOTIFIED' then 0 when 'OPEN' then 1 else 2 end, r.created_at desc, r.id desc limit :n offset :o",
                params(tenantId, branches, status, branchId, like).addValue("n", limit).addValue("o", offset), (rs, n) -> row(rs));
    }

    public long count(UUID tenantId, java.util.Collection<UUID> branches, String status, UUID branchId, String like) {
        Long n = jdbc.queryForObject("select count(*) from stock_request r join party p on p.id = r.customer_id and p.tenant_id = r.tenant_id where r.tenant_id = :tenantId" + where(status, branchId, like),
                params(tenantId, branches, status, branchId, like), Long.class);
        return n == null ? 0 : n;
    }

    public java.util.Map<String, Long> counts(UUID tenantId, java.util.Collection<UUID> branches) {
        return jdbc.query("select status, count(*) from stock_request where tenant_id = :tenantId and branch_id in (:branches) group by status", new MapSqlParameterSource("tenantId", tenantId).addValue("branches", branches), rs -> {
            java.util.Map<String, Long> m = new java.util.HashMap<>();
            while (rs.next()) {
                m.put(rs.getString(1), rs.getLong(2));
            }
            return m;
        });
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean lock) {
        return jdbc.query(SELECT.replace(" where r.tenant_id", " where r.tenant_id").concat(" and r.id = :id").concat(lock ? " for update of r" : ""), new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> row(rs)).stream().findFirst();
    }

    /** Every waiting request of the tenant, oldest first (the arrival check). */
    public List<Row> open(UUID tenantId) {
        return jdbc.query(SELECT + " and r.status = 'OPEN' order by r.created_at, r.id", new MapSqlParameterSource("tenantId", tenantId), (rs, n) -> row(rs));
    }

    /** The medicine's name when it is an active medicine of the tenant. */
    public Optional<String> itemName(UUID tenantId, UUID itemId) {
        return jdbc.query("select name from item where tenant_id = :tenantId and id = :id and is_active", new MapSqlParameterSource("tenantId", tenantId).addValue("id", itemId), (rs, n) -> rs.getString(1)).stream().findFirst();
    }

    /** False when the same customer already waits for this medicine at this branch, or the id was used. */
    public boolean insert(UUID tenantId, UUID id, UUID branchId, UUID customerId, UUID itemId, String itemName, BigDecimal qty, String note, boolean fed, UUID by, Instant now) {
        return jdbc.update("""
                insert into stock_request (id, tenant_id, branch_id, customer_id, item_id, item_name, qty, note, short_book_fed, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :customerId, :itemId, :itemName, :qty, :note, :fed, :now, :by, :now, :by)
                on conflict do nothing""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("branchId", branchId).addValue("customerId", customerId).addValue("itemId", itemId).addValue("itemName", itemName)
                        .addValue("qty", qty).addValue("note", note, java.sql.Types.VARCHAR).addValue("fed", fed).addValue("now", Timestamp.from(now)).addValue("by", by, java.sql.Types.OTHER)) == 1;
    }

    /** OPEN to NOTIFIED; false when it was no longer open (another run got it first). */
    public boolean markNotified(UUID tenantId, UUID id, Instant now) {
        return jdbc.update("update stock_request set status = 'NOTIFIED', notified_at = :now, notify_status = 'NOT_SENT', notify_channel = 'NONE', updated_at = :now, version = version + 1 where tenant_id = :tenantId and id = :id and status = 'OPEN'",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("now", Timestamp.from(now))) == 1;
    }

    public void recordDelivery(UUID tenantId, UUID id, String channel, String status) {
        jdbc.update("update stock_request set notify_channel = :channel, notify_status = :status where tenant_id = :tenantId and id = :id", new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("channel", channel).addValue("status", status));
    }

    /** OPEN or NOTIFIED to FULFILLED. */
    public void fulfil(UUID tenantId, UUID id, UUID by, Instant now) {
        jdbc.update("update stock_request set status = 'FULFILLED', closed_at = :now, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("now", Timestamp.from(now)).addValue("by", by, java.sql.Types.OTHER));
    }

    public void cancel(UUID tenantId, UUID id, String reason, UUID by, Instant now) {
        jdbc.update("update stock_request set status = 'CANCELLED', closed_at = :now, close_reason = :reason, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("reason", reason).addValue("now", Timestamp.from(now)).addValue("by", by, java.sql.Types.OTHER));
    }

    /** Adds the medicine to the branch's short book unless it is already waiting there; true when a new entry was made. */
    public boolean feedShortBook(UUID tenantId, UUID branchId, UUID itemId, BigDecimal qty, String note, UUID by, Instant now) {
        return jdbc.update("""
                insert into short_book_entry (id, tenant_id, branch_id, item_id, qty, note, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :itemId, :qty, :note, :now, :by, :now, :by)
                on conflict (tenant_id, branch_id, item_id) where status = 'OPEN' do nothing""",
                new MapSqlParameterSource("id", com.setupsworks.marunthagam.common.persistence.Uuids.v7()).addValue("tenantId", tenantId).addValue("branchId", branchId).addValue("itemId", itemId).addValue("qty", qty)
                        .addValue("note", note, java.sql.Types.VARCHAR).addValue("now", Timestamp.from(now)).addValue("by", by, java.sql.Types.OTHER)) == 1;
    }

    public List<UUID> activeTenantIds() {
        return jdbc.queryForList("select distinct tenant_id from stock_request where status = 'OPEN'", new MapSqlParameterSource(), UUID.class);
    }
}
