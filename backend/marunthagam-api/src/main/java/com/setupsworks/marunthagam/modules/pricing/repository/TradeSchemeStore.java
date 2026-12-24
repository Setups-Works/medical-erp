package com.setupsworks.marunthagam.modules.pricing.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeState;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeKind;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Trade schemes (PRC-05, PRC-10, WHS-08): plain JDBC under the caller's RLS tenant, also filtering on tenant_id so the
 * tenant-leading indexes are used. Every value is a bound parameter. Medicine and retailer names are read from
 * {@code item} and {@code party} directly, as the other read sides do.
 */
@Repository
public class TradeSchemeStore {

    public record Row(UUID id, String name, TradeSchemeKind kind, UUID itemId, String itemName, UUID partyId,
            String partyName, BigDecimal minSpend, BigDecimal discountPct, UUID freeItemId, String freeItemName,
            BigDecimal freeQty, LocalDate validFrom, LocalDate validTo, boolean active, String notes, long version,
            Instant updatedAt) {
    }

    /** What a save writes. */
    public record Values(String name, TradeSchemeKind kind, UUID itemId, UUID partyId, BigDecimal minSpend,
            BigDecimal discountPct, UUID freeItemId, BigDecimal freeQty, LocalDate validFrom, LocalDate validTo,
            boolean active, String notes) {
    }

    private static final String SELECT = """
            select s.id, s.name, s.kind, s.item_id, i.name as item_name, s.party_id, p.name as party_name,
                   s.min_spend, s.discount_pct, s.free_item_id, f.name as free_item_name, s.free_qty,
                   s.valid_from, s.valid_to, s.active, s.notes, s.version, s.updated_at
              from trade_scheme s
              left join item i on i.tenant_id = s.tenant_id and i.id = s.item_id
              left join party p on p.tenant_id = s.tenant_id and p.id = s.party_id
              left join item f on f.tenant_id = s.tenant_id and f.id = s.free_item_id
             where s.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    TradeSchemeStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(UUID tenantId, String search, TradeSchemeKind kind, SchemeState state, UUID partyId,
            LocalDate today) {
        MapSqlParameterSource p = scope(tenantId, today);
        Long n = jdbc.queryForObject("select count(*) from (" + SELECT + filters(search, kind, state, partyId, p)
                + ") x", p, Long.class);
        return n == null ? 0 : n;
    }

    /** By name, then the newest start first; ties by id so pages never overlap. */
    public List<Row> page(UUID tenantId, String search, TradeSchemeKind kind, SchemeState state, UUID partyId,
            LocalDate today, int offset, int limit) {
        MapSqlParameterSource p = scope(tenantId, today).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + filters(search, kind, state, partyId, p)
                + " order by lower(s.name), s.valid_from desc, s.id offset :offset limit :limit", p,
                TradeSchemeStore::row);
    }

    public Optional<Row> find(UUID tenantId, UUID id) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("id", id);
        return jdbc.query(SELECT + " and s.id = :id", p, TradeSchemeStore::row).stream().findFirst();
    }

    /** Every active scheme of the tenant, for the friendly overlap check and for evaluating a bill. */
    public List<Row> allActive(UUID tenantId, UUID exceptId) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("exceptId", exceptId);
        return jdbc.query(SELECT + " and s.active and (cast(:exceptId as uuid) is null or s.id <> :exceptId)", p,
                TradeSchemeStore::row);
    }

    public UUID insert(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into trade_scheme (id, tenant_id, name, kind, item_id, party_id, min_spend, discount_pct,
                                          free_item_id, free_qty, valid_from, valid_to, active, notes,
                                          created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, :kind, :itemId, :partyId, :minSpend, :discountPct, :freeItemId,
                        :freeQty, :validFrom, :validTo, :active, :notes, :now, :userId, :now, :userId)""",
                values(v).addValue("id", id).addValue("tenantId", tenantId).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
        return id;
    }

    /** Optimistic update: false when the version moved on (someone else saved first). */
    public boolean update(UUID tenantId, UUID id, long version, Values v, UUID userId, Instant now) {
        return jdbc.update("""
                update trade_scheme
                   set name = :name, kind = :kind, item_id = :itemId, party_id = :partyId, min_spend = :minSpend,
                       discount_pct = :discountPct, free_item_id = :freeItemId, free_qty = :freeQty,
                       valid_from = :validFrom, valid_to = :validTo, active = :active, notes = :notes,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                values(v).addValue("id", id).addValue("tenantId", tenantId).addValue("version", version)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId)) == 1;
    }

    private static MapSqlParameterSource values(Values v) {
        return new MapSqlParameterSource("name", v.name()).addValue("kind", v.kind().name())
                .addValue("itemId", v.itemId()).addValue("partyId", v.partyId()).addValue("minSpend", v.minSpend())
                .addValue("discountPct", v.discountPct()).addValue("freeItemId", v.freeItemId())
                .addValue("freeQty", v.freeQty()).addValue("validFrom", v.validFrom()).addValue("validTo", v.validTo())
                .addValue("active", v.active()).addValue("notes", v.notes());
    }

    private static MapSqlParameterSource scope(UUID tenantId, LocalDate today) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("today", today);
    }

    private static String filters(String search, TradeSchemeKind kind, SchemeState state, UUID partyId,
            MapSqlParameterSource p) {
        StringBuilder where = new StringBuilder();
        if (search != null) {
            where.append(" and (lower(s.name) like :pattern escape '\\' or lower(i.name) like :pattern escape '\\'"
                    + " or lower(p.name) like :pattern escape '\\')");
            p.addValue("pattern", "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%");
        }
        if (kind != null) {
            where.append(" and s.kind = :kind");
            p.addValue("kind", kind.name());
        }
        if (partyId != null) {
            where.append(" and s.party_id = :partyId");
            p.addValue("partyId", partyId);
        }
        if (state != null) {
            where.append(switch (state) {
                case OFF -> " and not s.active";
                case UPCOMING -> " and s.active and s.valid_from > :today";
                case ENDED -> " and s.active and s.valid_to < :today";
                case CURRENT -> " and s.active and s.valid_from <= :today and (s.valid_to is null or s.valid_to >= :today)";
            });
        }
        return where.toString();
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("name"),
                TradeSchemeKind.valueOf(rs.getString("kind")), rs.getObject("item_id", UUID.class),
                rs.getString("item_name"), rs.getObject("party_id", UUID.class), rs.getString("party_name"),
                rs.getBigDecimal("min_spend"), rs.getBigDecimal("discount_pct"),
                rs.getObject("free_item_id", UUID.class), rs.getString("free_item_name"), rs.getBigDecimal("free_qty"),
                rs.getObject("valid_from", LocalDate.class), rs.getObject("valid_to", LocalDate.class),
                rs.getBoolean("active"), rs.getString("notes"), rs.getLong("version"),
                rs.getTimestamp("updated_at").toInstant());
    }
}
