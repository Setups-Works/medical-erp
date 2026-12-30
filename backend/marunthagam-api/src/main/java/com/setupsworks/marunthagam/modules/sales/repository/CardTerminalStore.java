package com.setupsworks.marunthagam.modules.sales.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code card_terminal}: the card machines of each branch (ADM-02). */
@Repository
public class CardTerminalStore {

    public record Values(UUID branchId, String name, String provider, String terminalCode, boolean active) {
    }

    public record Row(UUID id, Values values, long version) {
    }

    private static final String SELECT = "select id, branch_id, name, provider, terminal_code, is_active, version from card_terminal where tenant_id = :tenantId";

    private final NamedParameterJdbcTemplate jdbc;

    CardTerminalStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> all(UUID tenantId, boolean activeOnly) {
        return jdbc.query(SELECT + (activeOnly ? " and is_active" : "") + " order by is_active desc, lower(name), id",
                new MapSqlParameterSource("tenantId", tenantId), CardTerminalStore::row);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and id = :id" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), CardTerminalStore::row).stream().findFirst();
    }

    /** The other machine that already uses the name in this branch, or the ID anywhere in the business. */
    public Optional<Row> clash(UUID tenantId, UUID exceptId, Values v) {
        return jdbc.query(SELECT + " and (cast(:id as uuid) is null or id <> :id) and ((branch_id = :branch and lower(name) = lower(:name)) or terminal_code = :code) limit 1",
                params(tenantId, exceptId, v, null, Instant.EPOCH), CardTerminalStore::row).stream().findFirst();
    }

    public void insert(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                insert into card_terminal (id, tenant_id, branch_id, name, provider, terminal_code, is_active, created_at,
                       created_by, updated_at, updated_by)
                values (:id, :tenantId, :branch, :name, :provider, :code, :active, :now, :by, :now, :by)""",
                params(tenantId, id, v, userId, now));
    }

    /** The branch never changes: bills already point at the machine there. */
    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update card_terminal set name = :name, provider = :provider, terminal_code = :code, is_active = :active,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id, Types.OTHER).addValue("branch", v.branchId())
                .addValue("name", v.name()).addValue("provider", v.provider(), Types.VARCHAR)
                .addValue("code", v.terminalCode(), Types.VARCHAR).addValue("active", v.active())
                .addValue("now", Timestamp.from(now)).addValue("by", userId, Types.OTHER);
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), new Values(rs.getObject("branch_id", UUID.class), rs.getString("name"),
                rs.getString("provider"), rs.getString("terminal_code"), rs.getBoolean("is_active")), rs.getLong("version"));
    }
}
