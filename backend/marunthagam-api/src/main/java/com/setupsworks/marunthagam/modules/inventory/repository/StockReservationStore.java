package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Stock reservations (INV-17). Every statement names the tenant; nothing here touches the stock ledger. */
@Repository
public class StockReservationStore {

    public record Row(UUID id, UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, BigDecimal qty, String sourceType, UUID sourceId, String reference,
            String status, LocalDate expiresOn, Instant createdAt, Instant releasedAt, String releaseReason, long version, BigDecimal onHand, BigDecimal reserved) {
    }

    public record Availability(UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, BigDecimal onHand, BigDecimal reserved, long claims) {
    }

    public record Filter(Collection<UUID> branches, String status, String sourceType, String like) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    StockReservationStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String ACTIVE = "(%s.status = 'ACTIVE' and (%s.expires_on is null or %s.expires_on >= :today))";

    private static String active(String a) {
        return ACTIVE.formatted(a, a, a);
    }

    private static final String ON_HAND = "(select coalesce(sum(s.qty), 0) from stock_balance s join batch b on b.id = s.batch_id and b.tenant_id = s.tenant_id "
            + "where s.tenant_id = r.tenant_id and s.branch_id = r.branch_id and b.item_id = r.item_id and b.status <> 'RECALLED')";

    private static final String AVAIL_ON_HAND = "(select coalesce(sum(s.qty), 0) from stock_balance s join batch b on b.id = s.batch_id and b.tenant_id = s.tenant_id "
            + "where s.tenant_id = :t and s.branch_id = r.branch_id and b.item_id = r.item_id and b.status <> 'RECALLED')";

    private final String reservedSql = "(select coalesce(sum(x.qty), 0) from stock_reservation x where x.tenant_id = r.tenant_id and x.branch_id = r.branch_id and x.item_id = r.item_id and " + active("x") + ")";

    private static final String SELECT = "select r.id, r.branch_id, br.name as branch_name, r.item_id, i.code, i.name, r.qty, r.source_type, r.source_id, r.reference, r.status, r.expires_on, r.created_at, "
            + "r.released_at, r.release_reason, r.version, ";

    private static final String FROM = " from stock_reservation r join branch br on br.id = r.branch_id and br.tenant_id = r.tenant_id join item i on i.id = r.item_id and i.tenant_id = r.tenant_id ";

    private static String where(Filter f) {
        StringBuilder w = new StringBuilder(" where r.tenant_id = :t and r.branch_id in (:branches)");
        if ("ACTIVE".equals(f.status())) {
            w.append(" and ").append(active("r"));
        } else if ("RELEASED".equals(f.status())) {
            w.append(" and not ").append(active("r"));
        }
        if (f.sourceType() != null) {
            w.append(" and r.source_type = :sourceType");
        }
        if (f.like() != null) {
            w.append(" and (lower(i.name) like :like escape '\\' or lower(coalesce(i.code, '')) like :like escape '\\' or lower(coalesce(r.reference, '')) like :like escape '\\')");
        }
        return w.toString();
    }

    private static MapSqlParameterSource params(UUID tenantId, LocalDate today, Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("today", Date.valueOf(today)).addValue("branches", f.branches().isEmpty() ? List.of(new UUID(0, 0)) : f.branches());
        if (f.sourceType() != null) {
            p.addValue("sourceType", f.sourceType());
        }
        if (f.like() != null) {
            p.addValue("like", f.like());
        }
        return p;
    }

    private Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp rel = rs.getTimestamp("released_at");
        Date exp = rs.getDate("expires_on");
        return new Row(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getObject("item_id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getBigDecimal("qty"), rs.getString("source_type"), rs.getObject("source_id", UUID.class), rs.getString("reference"), rs.getString("status"), exp == null ? null : exp.toLocalDate(),
                rs.getTimestamp("created_at").toInstant(), rel == null ? null : rel.toInstant(), rs.getString("release_reason"), rs.getLong("version"), rs.getBigDecimal("on_hand"), rs.getBigDecimal("reserved"));
    }

    public long count(UUID tenantId, LocalDate today, Filter f) {
        Long n = jdbc.queryForObject("select count(*)" + FROM + where(f), params(tenantId, today, f), Long.class);
        return n == null ? 0 : n;
    }

    public List<Row> page(UUID tenantId, LocalDate today, Filter f, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, today, f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + ON_HAND + " as on_hand, " + reservedSql + " as reserved" + FROM + where(f) + " order by r.created_at desc, r.id offset :offset limit :limit", p, (rs, n) -> row(rs));
    }

    public Optional<Row> find(UUID tenantId, LocalDate today, UUID id, boolean forUpdate) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("today", Date.valueOf(today)).addValue("id", id);
        return jdbc.query(SELECT + ON_HAND + " as on_hand, " + reservedSql + " as reserved" + FROM + " where r.tenant_id = :t and r.id = :id" + (forUpdate ? " for update of r" : ""), p, (rs, n) -> row(rs)).stream().findFirst();
    }

    public Optional<UUID> findByKey(UUID tenantId, UUID key) {
        return jdbc.query("select id from stock_reservation where tenant_id = :t and idempotency_key = :k", new MapSqlParameterSource("t", tenantId).addValue("k", key), (rs, n) -> rs.getObject(1, UUID.class)).stream().findFirst();
    }

    /** Active claims of the source, count by status (for the summary). */
    public long countActive(UUID tenantId, LocalDate today, Collection<UUID> branches) {
        Long n = jdbc.queryForObject("select count(*) from stock_reservation r where r.tenant_id = :t and r.branch_id in (:branches) and " + active("r"),
                new MapSqlParameterSource("t", tenantId).addValue("today", Date.valueOf(today)).addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches), Long.class);
        return n == null ? 0 : n;
    }

    public BigDecimal onHand(UUID tenantId, UUID branchId, UUID itemId) {
        return jdbc.queryForObject("select coalesce(sum(s.qty), 0) from stock_balance s join batch b on b.id = s.batch_id and b.tenant_id = s.tenant_id where s.tenant_id = :t and s.branch_id = :b and b.item_id = :i and b.status <> 'RECALLED'",
                new MapSqlParameterSource("t", tenantId).addValue("b", branchId).addValue("i", itemId), BigDecimal.class);
    }

    public BigDecimal reserved(UUID tenantId, LocalDate today, UUID branchId, UUID itemId) {
        return jdbc.queryForObject("select coalesce(sum(r.qty), 0) from stock_reservation r where r.tenant_id = :t and r.branch_id = :b and r.item_id = :i and " + active("r"),
                new MapSqlParameterSource("t", tenantId).addValue("today", Date.valueOf(today)).addValue("b", branchId).addValue("i", itemId), BigDecimal.class);
    }

    /** Serialises reservations of one medicine at one branch so two manual reservations can't both pass the availability check. */
    public void lock(UUID tenantId, UUID branchId, UUID itemId) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(:k, 0))::text", new MapSqlParameterSource("k", tenantId + ":" + branchId + ":" + itemId), String.class);
    }

    public UUID insert(UUID id, UUID tenantId, UUID branchId, UUID itemId, BigDecimal qty, String sourceType, UUID sourceId, String reference, LocalDate expiresOn, UUID key, UUID userId, Instant now) {
        jdbc.update("insert into stock_reservation (id, tenant_id, branch_id, item_id, qty, source_type, source_id, reference, expires_on, idempotency_key, created_at, created_by, updated_at, updated_by) "
                + "values (:id, :t, :b, :i, :q, :st, :sid, :ref, :exp, :k, :now, :u, :now, :u)",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("b", branchId).addValue("i", itemId).addValue("q", qty).addValue("st", sourceType)
                        .addValue("sid", sourceId, Types.OTHER).addValue("ref", reference).addValue("exp", expiresOn == null ? null : Date.valueOf(expiresOn), Types.DATE)
                        .addValue("k", key, Types.OTHER).addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER));
        return id;
    }

    /** Releases the active claims of a source (or the one claim {@code id}); returns how many. */
    public int releaseSource(UUID tenantId, String sourceType, UUID sourceId, String reason, UUID userId, Instant now) {
        return jdbc.update("update stock_reservation set status = 'RELEASED', released_at = :now, released_by = :u, release_reason = :why, updated_at = :now, updated_by = :u, version = version + 1 "
                + "where tenant_id = :t and source_type = :st and source_id = :sid and status = 'ACTIVE'",
                new MapSqlParameterSource("t", tenantId).addValue("st", sourceType).addValue("sid", sourceId).addValue("why", reason).addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER));
    }

    public int release(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        return jdbc.update("update stock_reservation set status = 'RELEASED', released_at = :now, released_by = :u, release_reason = :why, updated_at = :now, updated_by = :u, version = version + 1 "
                + "where tenant_id = :t and id = :id and status = 'ACTIVE'",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("why", reason).addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER));
    }

    /** What is on hand and reserved per branch and medicine that has an active claim (the availability view). */
    public long countAvailability(UUID tenantId, LocalDate today, Collection<UUID> branches, String like) {
        Long n = jdbc.queryForObject("select count(*) from (select r.branch_id, r.item_id from stock_reservation r join item i on i.id = r.item_id and i.tenant_id = r.tenant_id where r.tenant_id = :t and r.branch_id in (:branches) and "
                + active("r") + (like == null ? "" : " and (lower(i.name) like :like escape '\\' or lower(coalesce(i.code, '')) like :like escape '\\')") + " group by r.branch_id, r.item_id) x", availParams(tenantId, today, branches, like), Long.class);
        return n == null ? 0 : n;
    }

    public List<Availability> availability(UUID tenantId, LocalDate today, Collection<UUID> branches, String like, int offset, int limit) {
        MapSqlParameterSource p = availParams(tenantId, today, branches, like).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("select r.branch_id, br.name, r.item_id, i.code, i.name as item_name, " + AVAIL_ON_HAND
                + " as on_hand, sum(r.qty) as reserved, count(*) as claims from stock_reservation r join branch br on br.id = r.branch_id and br.tenant_id = r.tenant_id join item i on i.id = r.item_id and i.tenant_id = r.tenant_id "
                + "where r.tenant_id = :t and r.branch_id in (:branches) and " + active("r") + (like == null ? "" : " and (lower(i.name) like :like escape '\\' or lower(coalesce(i.code, '')) like :like escape '\\')")
                + " group by r.branch_id, br.name, r.item_id, i.code, i.name order by (" + "sum(r.qty)" + ") desc, i.name offset :offset limit :limit", p,
                (rs, n) -> new Availability(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getLong(8)));
    }

    private static MapSqlParameterSource availParams(UUID tenantId, LocalDate today, Collection<UUID> branches, String like) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("today", Date.valueOf(today)).addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches);
        if (like != null) {
            p.addValue("like", like);
        }
        return p;
    }
}
