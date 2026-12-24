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
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeUse;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Free-quantity schemes (PRC-04): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well so the
 * tenant-leading index is used. Every value is a bound parameter; only fixed clause text is joined. The medicine's
 * name and code are read from {@code item} directly (as the other read sides do).
 */
@Repository
public class FreeQtySchemeStore {

    public record Row(UUID id, UUID itemId, String itemCode, String itemName, SchemeUse appliesTo, BigDecimal buyQty,
            BigDecimal freeQty, LocalDate validFrom, LocalDate validTo, boolean active, String notes, long version,
            Instant updatedAt) {
    }

    /** What a save writes. */
    public record Values(UUID itemId, SchemeUse appliesTo, BigDecimal buyQty, BigDecimal freeQty, LocalDate validFrom,
            LocalDate validTo, boolean active, String notes) {
    }

    private static final String SELECT = """
            select s.id, s.item_id, m.code as item_code, m.name as item_name, s.applies_to, s.buy_qty, s.free_qty,
                   s.valid_from, s.valid_to, s.active, s.notes, s.version, s.updated_at
              from free_qty_scheme s
              join item m on m.tenant_id = s.tenant_id and m.id = s.item_id
             where s.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    FreeQtySchemeStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(UUID tenantId, String search, SchemeUse use, SchemeState state, LocalDate today) {
        MapSqlParameterSource p = scope(tenantId, today);
        Long n = jdbc.queryForObject("select count(*) from (" + SELECT + filters(search, use, state, p) + ") x", p,
                Long.class);
        return n == null ? 0 : n;
    }

    /** By medicine name, then the newest start first; ties by id so pages never overlap. */
    public List<Row> page(UUID tenantId, String search, SchemeUse use, SchemeState state, LocalDate today, int offset,
            int limit) {
        MapSqlParameterSource p = scope(tenantId, today).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + filters(search, use, state, p)
                + " order by lower(m.name), m.id, s.valid_from desc, s.id offset :offset limit :limit", p,
                FreeQtySchemeStore::row);
    }

    public Optional<Row> find(UUID tenantId, UUID id) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("id", id);
        return jdbc.query(SELECT + " and s.id = :id", p, FreeQtySchemeStore::row).stream().findFirst();
    }

    /** Active schemes of one medicine other than {@code exceptId}, for the friendly overlap check before saving. */
    public List<Row> activeOfItem(UUID tenantId, UUID itemId, UUID exceptId) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("itemId", itemId)
                .addValue("exceptId", exceptId);
        return jdbc.query(SELECT + " and s.item_id = :itemId and s.active and (cast(:exceptId as uuid) is null "
                + "or s.id <> :exceptId) order by s.valid_from", p, FreeQtySchemeStore::row);
    }

    public UUID insert(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into free_qty_scheme (id, tenant_id, item_id, applies_to, buy_qty, free_qty, valid_from,
                                             valid_to, active, notes, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :itemId, :appliesTo, :buyQty, :freeQty, :validFrom, :validTo, :active, :notes,
                        :now, :userId, :now, :userId)""", values(v).addValue("id", id).addValue("tenantId", tenantId)
                .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    /** Optimistic update: false when the version moved on (someone else saved first). */
    public boolean update(UUID tenantId, UUID id, long version, Values v, UUID userId, Instant now) {
        return jdbc.update("""
                update free_qty_scheme
                   set item_id = :itemId, applies_to = :appliesTo, buy_qty = :buyQty, free_qty = :freeQty,
                       valid_from = :validFrom, valid_to = :validTo, active = :active, notes = :notes,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                values(v).addValue("id", id).addValue("tenantId", tenantId).addValue("version", version)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId)) == 1;
    }

    private static MapSqlParameterSource values(Values v) {
        return new MapSqlParameterSource("itemId", v.itemId()).addValue("appliesTo", v.appliesTo().name())
                .addValue("buyQty", v.buyQty()).addValue("freeQty", v.freeQty()).addValue("validFrom", v.validFrom())
                .addValue("validTo", v.validTo()).addValue("active", v.active()).addValue("notes", v.notes());
    }

    private static MapSqlParameterSource scope(UUID tenantId, LocalDate today) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("today", today);
    }

    private static String filters(String search, SchemeUse use, SchemeState state, MapSqlParameterSource p) {
        StringBuilder where = new StringBuilder();
        if (search != null) {
            where.append(" and (lower(m.name) like :pattern escape '\\' or lower(m.code) like :pattern escape '\\')");
            p.addValue("pattern", "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%");
        }
        if (use != null) {
            // "Used on sales" lists the sales-only and the both-ways schemes; BOTH lists only the both-ways ones.
            where.append(use == SchemeUse.BOTH ? " and s.applies_to = 'BOTH'"
                    : " and s.applies_to in (:use, 'BOTH')");
            p.addValue("use", use.name());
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
        return new Row(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class), rs.getString("item_code"),
                rs.getString("item_name"), SchemeUse.valueOf(rs.getString("applies_to")), rs.getBigDecimal("buy_qty"),
                rs.getBigDecimal("free_qty"), rs.getObject("valid_from", LocalDate.class),
                rs.getObject("valid_to", LocalDate.class), rs.getBoolean("active"), rs.getString("notes"),
                rs.getLong("version"), rs.getTimestamp("updated_at").toInstant());
    }
}
