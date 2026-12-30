package com.setupsworks.marunthagam.modules.compliance.repository;

import java.sql.Date;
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

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The tenant's pharmacists: plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class PharmacistStore {

    /** What a pharmacist holds; text is already tidied and blank is null. */
    public record Values(String name, String regNo, String councilState, String qualification, String phone,
            UUID branchId, LocalDate validUntil, String notes, boolean active, UUID userId) {
    }

    public record Row(UUID id, Values values, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    /** Counts under the same search and branch filter as the list, whatever the status. */
    public record Counts(long active, long inactive, long expiring, long expired) {
    }

    private static final String SELECT = "select id, name, reg_no, council_state, qualification, phone, branch_id, "
            + "valid_until, notes, is_active, user_id, updated_at, version from pharmacist where tenant_id = :tenantId";

    private final NamedParameterJdbcTemplate jdbc;

    PharmacistStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Name or registration number containing {@code q}; names starting with it first, then by name. A branch filter
     * keeps that branch's pharmacists and those who work at every branch (branch null).
     */
    public Page page(UUID tenantId, String q, Boolean active, UUID branchId, int offset, int limit) {
        MapSqlParameterSource p = filters(tenantId, q, branchId).addValue("active", active)
                .addValue("starts", q == null ? null : like(q, true)).addValue("offset", offset)
                .addValue("limit", limit);
        String where = where(q, branchId) + (active == null ? "" : " and is_active = :active");
        Long total = jdbc.queryForObject("select count(*) from pharmacist where tenant_id = :tenantId" + where, p,
                Long.class);
        String order = (q == null ? " order by " : " order by (lower(name) like :starts escape '\\') desc, ")
                + "lower(name), id offset :offset limit :limit";
        return new Page(jdbc.query(SELECT + where + order, p, (rs, n) -> row(rs)), total == null ? 0 : total);
    }

    public Counts counts(UUID tenantId, String q, UUID branchId, LocalDate today, int warningDays) {
        MapSqlParameterSource p = filters(tenantId, q, branchId).addValue("today", Date.valueOf(today))
                .addValue("soon", Date.valueOf(today.plusDays(warningDays)));
        return jdbc.queryForObject("""
                select count(*) filter (where is_active) as active,
                       count(*) filter (where not is_active) as inactive,
                       count(*) filter (where is_active and valid_until >= :today and valid_until <= :soon) as expiring,
                       count(*) filter (where is_active and valid_until < :today) as expired
                  from pharmacist where tenant_id = :tenantId""" + where(q, branchId), p,
                (rs, n) -> new Counts(rs.getLong("active"), rs.getLong("inactive"), rs.getLong("expiring"),
                        rs.getLong("expired")));
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and id = :id" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> row(rs)).stream()
                .findFirst();
    }

    /** The same normalisation as {@code ux_pharmacist_tenant_registration}: case and spaces ignored. */
    public boolean registrationTaken(UUID tenantId, String regNo, String councilState, UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from pharmacist where tenant_id = :tenantId and council_state = :council
                                  and lower(regexp_replace(reg_no, '\\s', '', 'g'))
                                      = lower(regexp_replace(:regNo, '\\s', '', 'g'))
                                  and id <> :id)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("regNo", regNo)
                        .addValue("council", councilState)
                        .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class));
    }

    /** One login is one pharmacist. */
    public boolean loginTaken(UUID tenantId, UUID loginId, UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from pharmacist where tenant_id = :tenantId and user_id = :login and id <> :id)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("login", loginId)
                        .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class));
    }

    public UUID insert(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into pharmacist (id, tenant_id, name, reg_no, council_state, qualification, phone, branch_id,
                    valid_until, notes, is_active, user_id, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, :regNo, :councilState, :qualification, :phone, :branchId, :validUntil,
                    :notes, :active, :login, :now, :userId, :now, :userId)""", params(tenantId, id, v, userId, now));
        return id;
    }

    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update pharmacist set name = :name, reg_no = :regNo, council_state = :councilState,
                       qualification = :qualification, phone = :phone, branch_id = :branchId,
                       valid_until = :validUntil, notes = :notes, is_active = :active, user_id = :login, updated_at = :now,
                       updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    private static MapSqlParameterSource filters(UUID tenantId, String q, UUID branchId) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("q", q == null ? null : like(q, false))
                .addValue("branchId", branchId);
    }

    private static String where(String q, UUID branchId) {
        return (q == null ? "" : " and (lower(name) like :q escape '\\' or lower(reg_no) like :q escape '\\')")
                + (branchId == null ? "" : " and (branch_id = :branchId or branch_id is null)");
    }

    private static Row row(ResultSet rs) throws SQLException {
        Date validUntil = rs.getDate("valid_until");
        return new Row(rs.getObject("id", UUID.class),
                new Values(rs.getString("name"), rs.getString("reg_no"), rs.getString("council_state"),
                        rs.getString("qualification"), rs.getString("phone"), rs.getObject("branch_id", UUID.class),
                        validUntil == null ? null : validUntil.toLocalDate(), rs.getString("notes"),
                        rs.getBoolean("is_active"), rs.getObject("user_id", UUID.class)),
                rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("name", v.name())
                .addValue("regNo", v.regNo()).addValue("councilState", v.councilState())
                .addValue("qualification", v.qualification()).addValue("phone", v.phone())
                .addValue("branchId", v.branchId())
                .addValue("validUntil", v.validUntil() == null ? null : Date.valueOf(v.validUntil()))
                .addValue("notes", v.notes()).addValue("active", v.active()).addValue("login", v.userId(), java.sql.Types.OTHER)
                .addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q, boolean startsWith) {
        String escaped = q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return (startsWith ? "" : "%") + escaped + "%";
    }
}
