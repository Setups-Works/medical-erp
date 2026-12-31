package com.setupsworks.marunthagam.modules.fieldsales.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code field_visit}: bound parameters, tenant filter plus RLS. */
@Repository
public class FieldVisitStore {

    public record Row(UUID id, UUID salesmanId, String salesmanName, UUID customerId, String customerName, Instant visitedAt,
            LocalDate visitDate, String outcome, String notes, boolean takenOffline, UUID orderId, long version) {
    }

    public record NewVisit(UUID id, UUID tenantId, UUID salesmanId, UUID customerId, Instant visitedAt, LocalDate visitDate,
            String outcome, String notes, boolean takenOffline, UUID orderId, UUID userId, Instant now) {
    }

    /** {@code salesmanId} and {@code customerId} null: all. */
    public record Filter(UUID salesmanId, UUID customerId, LocalDate from, LocalDate to) {
    }

    private static final String FROM = """
              from field_visit v
              join salesman s on s.id = v.salesman_id and s.tenant_id = v.tenant_id
              join party p on p.id = v.customer_id and p.tenant_id = v.tenant_id
             where v.tenant_id = :t""";
    private static final String SELECT = """
            select v.id, v.salesman_id, s.name as salesman_name, v.customer_id, p.name as customer_name, v.visited_at,
                   v.visit_date, v.outcome, v.notes, v.taken_offline, v.sales_order_id, v.version
            """ + FROM;

    private final NamedParameterJdbcTemplate jdbc;

    FieldVisitStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Row> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " and v.id = :id", params(tenantId).addValue("id", id), FieldVisitStore::row).stream().findFirst();
    }

    public List<Row> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + where(f, p) + " order by v.visited_at desc, v.id desc offset :offset limit :limit", p, FieldVisitStore::row);
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = params(tenantId);
        return jdbc.queryForObject("select count(*) " + FROM + where(f, p), p, Long.class);
    }

    /** The same visit sent twice at once waits here, so the second one finds the first. Held until the transaction ends. */
    public void lock(UUID id) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(:id, 0))", new MapSqlParameterSource("id", id.toString()), rs -> { });
    }

    /** Throws DuplicateKeyException when the id is used, here or by another business. */
    public void insert(NewVisit v) {
        jdbc.update("""
                insert into field_visit (id, tenant_id, salesman_id, customer_id, visited_at, visit_date, outcome, notes,
                                         taken_offline, sales_order_id, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :s, :c, :at, :day, :outcome, :notes, :offline, :order, :now, :by, :now, :by)""",
                params(v.tenantId()).addValue("id", v.id()).addValue("s", v.salesmanId()).addValue("c", v.customerId())
                        .addValue("at", Timestamp.from(v.visitedAt())).addValue("day", v.visitDate()).addValue("outcome", v.outcome())
                        .addValue("notes", v.notes()).addValue("offline", v.takenOffline()).addValue("order", v.orderId())
                        .addValue("now", Timestamp.from(v.now())).addValue("by", v.userId()));
    }

    public int countCustomer(UUID tenantId, UUID customerId) {
        return jdbc.queryForObject("select count(*) from field_visit where tenant_id = :t and customer_id = :c",
                params(tenantId).addValue("c", customerId), Integer.class);
    }

    public int repointCustomer(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("update field_visit set customer_id = :keep, updated_at = now(), version = version + 1 where tenant_id = :t and customer_id = :merged",
                params(tenantId).addValue("keep", keepId).addValue("merged", mergedId));
    }

    // ------------------------------------------------------------------ whose login is which salesman

    public Optional<UUID> salesmanOf(UUID tenantId, UUID userId) {
        return jdbc.queryForList("select salesman_id from salesman_login where tenant_id = :t and user_id = :u",
                params(tenantId).addValue("u", userId), UUID.class).stream().findFirst();
    }

    /** User id by salesman id. */
    public Map<UUID, UUID> logins(UUID tenantId) {
        Map<UUID, UUID> out = new java.util.HashMap<>();
        jdbc.query("select salesman_id, user_id from salesman_login where tenant_id = :t", params(tenantId),
                rs -> { out.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)); });
        return out;
    }

    public void link(UUID tenantId, UUID salesmanId, UUID userId, UUID by, Instant now) {
        jdbc.update("""
                insert into salesman_login (tenant_id, salesman_id, user_id, created_at, created_by, updated_at, updated_by)
                values (:t, :s, :u, :now, :by, :now, :by)
                on conflict (tenant_id, salesman_id) do update set user_id = excluded.user_id, updated_at = excluded.updated_at,
                    updated_by = excluded.updated_by, version = salesman_login.version + 1""",
                params(tenantId).addValue("s", salesmanId).addValue("u", userId).addValue("by", by).addValue("now", Timestamp.from(now)));
    }

    public void unlink(UUID tenantId, UUID salesmanId) {
        jdbc.update("delete from salesman_login where tenant_id = :t and salesman_id = :s", params(tenantId).addValue("s", salesmanId));
    }

    private static MapSqlParameterSource params(UUID tenantId) {
        return new MapSqlParameterSource("t", tenantId);
    }

    private static String where(Filter f, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder();
        if (f.salesmanId() != null) {
            w.append(" and v.salesman_id = :s");
            p.addValue("s", f.salesmanId());
        }
        if (f.customerId() != null) {
            w.append(" and v.customer_id = :c");
            p.addValue("c", f.customerId());
        }
        if (f.from() != null) {
            w.append(" and v.visit_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            w.append(" and v.visit_date <= :to");
            p.addValue("to", f.to());
        }
        return w.toString();
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("salesman_id", UUID.class), rs.getString("salesman_name"),
                rs.getObject("customer_id", UUID.class), rs.getString("customer_name"), rs.getTimestamp("visited_at").toInstant(),
                rs.getObject("visit_date", LocalDate.class), rs.getString("outcome"), rs.getString("notes"),
                rs.getBoolean("taken_offline"), rs.getObject("sales_order_id", UUID.class), rs.getLong("version"));
    }
}
