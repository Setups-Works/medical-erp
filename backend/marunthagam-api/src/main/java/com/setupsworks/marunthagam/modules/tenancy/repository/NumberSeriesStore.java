package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Number series (PLT-05): plain JDBC under the caller's RLS tenant, filtering on {@code tenant_id} as well. Also the
 * allocator's single atomic UPDATE.
 */
@Repository
public class NumberSeriesStore {

    /** What the page edits; the prefix is already upper-case. */
    public record Values(String prefix, int padding, long nextValue, boolean active) {
    }

    public record Row(UUID id, UUID branchId, String branchName, String docType, UUID fyId, LocalDate fyStart,
            LocalDate fyEnd, UUID deviceId, Values values, long issuedCount, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    public record BranchOption(UUID id, String name, String code) {
    }

    public record FyOption(UUID id, LocalDate start, LocalDate end, String status) {
    }

    /** The result of taking one number. */
    public record Taken(UUID id, String prefix, int padding, long sequence, LocalDate fyStart, LocalDate fyEnd) {
    }

    private static final String SELECT = """
            select ns.id, ns.branch_id, b.name as branch_name, ns.doc_type, ns.fy_id, fy.start_date, fy.end_date,
                   ns.device_id, ns.prefix, ns.padding, ns.next_value, ns.is_active, ns.issued_count,
                   ns.updated_at, ns.version
              from number_series ns
              join branch b on b.id = ns.branch_id and b.tenant_id = ns.tenant_id
              join financial_year fy on fy.id = ns.fy_id and fy.tenant_id = ns.tenant_id
             where ns.tenant_id = :tenantId""";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("doc_type"),
            rs.getObject("fy_id", UUID.class), rs.getDate("start_date").toLocalDate(),
            rs.getDate("end_date").toLocalDate(), rs.getObject("device_id", UUID.class),
            new Values(rs.getString("prefix"), rs.getInt("padding"), rs.getLong("next_value"),
                    rs.getBoolean("is_active")),
            rs.getLong("issued_count"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    NumberSeriesStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Newest financial year first, then branch name, then document type. Every filter is optional. */
    public Page page(UUID tenantId, UUID branchId, String docType, UUID fyId, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                .addValue("docType", docType).addValue("fyId", fyId).addValue("active", active)
                .addValue("offset", offset).addValue("limit", limit);
        String where = (branchId == null ? "" : " and ns.branch_id = :branchId")
                + (docType == null ? "" : " and ns.doc_type = :docType")
                + (fyId == null ? "" : " and ns.fy_id = :fyId")
                + (active == null ? "" : " and ns.is_active = :active");
        Long total = jdbc.queryForObject("select count(*) from number_series ns where ns.tenant_id = :tenantId" + where,
                p, Long.class);
        List<Row> rows = jdbc.query(SELECT + where
                + " order by fy.start_date desc, lower(b.name), ns.doc_type, ns.id offset :offset limit :limit", p, ROW);
        return new Page(rows, total == null ? 0 : total);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and ns.id = :id" + (forUpdate ? " for update of ns" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    public List<BranchOption> branches(UUID tenantId) {
        return jdbc.query("""
                select id, name, code from branch where tenant_id = :tenantId
                 order by is_head_office desc, created_at, id""", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new BranchOption(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("code")));
    }

    public List<FyOption> financialYears(UUID tenantId) {
        return jdbc.query("""
                select id, start_date, end_date, status from financial_year where tenant_id = :tenantId
                 order by start_date desc, id""", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new FyOption(rs.getObject("id", UUID.class), rs.getDate("start_date").toLocalDate(),
                        rs.getDate("end_date").toLocalDate(), rs.getString("status")));
    }

    public boolean branchExists(UUID tenantId, UUID id) {
        return exists("select exists (select 1 from branch where tenant_id = :tenantId and id = :id)", tenantId, id);
    }

    public Optional<FyOption> financialYear(UUID tenantId, UUID id) {
        return jdbc.query("select id, start_date, end_date, status from financial_year "
                + "where tenant_id = :tenantId and id = :id", new MapSqlParameterSource("tenantId", tenantId)
                        .addValue("id", id), (rs, n) -> new FyOption(rs.getObject("id", UUID.class),
                                rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate(),
                                rs.getString("status"))).stream().findFirst();
    }

    /** Every branch has its own active series of this type in the financial year holding {@code on} (false with no branch). */
    public boolean everyBranchHas(UUID tenantId, String docType, LocalDate on) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select count(*) > 0 and bool_and(exists (
                           select 1 from number_series s
                             join financial_year y on y.id = s.fy_id and y.tenant_id = s.tenant_id
                            where s.tenant_id = b.tenant_id and s.branch_id = b.id and s.doc_type = :docType
                              and s.device_id is null and s.is_active and :on between y.start_date and y.end_date))
                  from branch b where b.tenant_id = :tenantId""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("docType", docType)
                        .addValue("on", java.sql.Date.valueOf(on)), Boolean.class));
    }

    /** A series for this branch, type and year already exists (the branch's own, no device). */
    public boolean scopeTaken(UUID tenantId, UUID branchId, String docType, UUID fyId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from number_series where tenant_id = :tenantId and branch_id = :branchId
                                  and doc_type = :docType and fy_id = :fyId and device_id is null)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("docType", docType).addValue("fyId", fyId), Boolean.class));
    }

    /** Another series of the tenant already prints this prefix in this year. */
    public boolean prefixTaken(UUID tenantId, String prefix, UUID fyId, UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from number_series where tenant_id = :tenantId and prefix = :prefix
                                  and fy_id = :fyId and id <> :id)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("prefix", prefix).addValue("fyId", fyId)
                        .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class));
    }

    public UUID insert(UUID tenantId, UUID branchId, String docType, UUID fyId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, next_value,
                                           is_active, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :docType, :fyId, :prefix, :padding, :nextValue, :active, :now,
                        :userId, :now, :userId)""", values(tenantId, id, v, userId, now).addValue("branchId", branchId)
                                .addValue("docType", docType).addValue("fyId", fyId));
        return id;
    }

    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update number_series set prefix = :prefix, padding = :padding, next_value = :nextValue,
                       is_active = :active, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", values(tenantId, id, v, userId, now));
    }

    /**
     * Takes one number: a single UPDATE that locks the row until the caller's transaction ends, so concurrent
     * callers queue and get consecutive values. Empty when there is no active series with room left; the caller then
     * asks {@link #find} why. Does not bump {@code version}: issuing is not an edit of the set-up.
     */
    public Optional<Taken> take(UUID tenantId, UUID branchId, String docType, UUID fyId, UUID deviceId, Instant now) {
        return jdbc.query("""
                with u as (
                    update number_series set next_value = next_value + 1, issued_count = issued_count + 1,
                           last_issued_at = :now
                     where tenant_id = :tenantId and branch_id = :branchId and doc_type = :docType and fy_id = :fyId
                       and device_id is not distinct from cast(:deviceId as uuid) and is_active
                       and next_value < power(10::numeric, padding)
                    returning id, tenant_id, fy_id, prefix, padding, next_value - 1 as seq)
                select u.id, u.prefix, u.padding, u.seq, fy.start_date, fy.end_date
                  from u join financial_year fy on fy.id = u.fy_id and fy.tenant_id = u.tenant_id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("docType", docType).addValue("fyId", fyId).addValue("deviceId", deviceId)
                        .addValue("now", Timestamp.from(now)),
                (rs, n) -> new Taken(rs.getObject("id", UUID.class), rs.getString("prefix"), rs.getInt("padding"),
                        rs.getLong("seq"), rs.getDate("start_date").toLocalDate(),
                        rs.getDate("end_date").toLocalDate())).stream().findFirst();
    }

    /** Makes a computer's series unless the scope or the prefix is taken; false then. */
    public Optional<UUID> insertForDevice(UUID tenantId, UUID branchId, String docType, UUID fyId, UUID deviceId, String prefix,
            int padding, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        int made = jdbc.update("""
                insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, device_id, prefix, padding, next_value,
                                           is_active, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :docType, :fyId, :deviceId, :prefix, :padding, :nextValue, :active, :now,
                        :userId, :now, :userId) on conflict do nothing""",
                values(tenantId, id, new Values(prefix, padding, 1, true), userId, now).addValue("branchId", branchId)
                        .addValue("docType", docType).addValue("fyId", fyId).addValue("deviceId", deviceId));
        return made == 1 ? Optional.of(id) : Optional.empty();
    }

    /** One series per branch, open year and document type that has none yet (V202612320700); how many were added. */
    public int addDefaults(UUID tenantId, UUID userId, Instant now) {
        Integer added = jdbc.queryForObject("select add_default_number_series(:tenantId, cast(:userId as uuid), :now)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("userId", userId)
                        .addValue("now", Timestamp.from(now)), Integer.class);
        return added == null ? 0 : added;
    }

    /** Notes a number a computer gave out itself: the next one is never at or below it. */
    public Optional<UUID> noteIssued(UUID tenantId, UUID branchId, String docType, UUID fyId, UUID deviceId, long sequence, Instant now) {
        return jdbc.queryForList("""
                update number_series set next_value = greatest(next_value, :seq + 1), issued_count = issued_count + 1,
                       last_issued_at = :now
                 where tenant_id = :tenantId and branch_id = :branchId and doc_type = :docType and fy_id = :fyId
                   and device_id = :deviceId
                returning id""", new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("docType", docType).addValue("fyId", fyId).addValue("deviceId", deviceId)
                        .addValue("seq", sequence).addValue("now", Timestamp.from(now)), UUID.class).stream().findFirst();
    }

    /** The series of a scope (any state), to explain why {@link #take} found nothing. */
    public Optional<Values> findScope(UUID tenantId, UUID branchId, String docType, UUID fyId, UUID deviceId) {
        return jdbc.query("""
                select prefix, padding, next_value, is_active from number_series
                 where tenant_id = :tenantId and branch_id = :branchId and doc_type = :docType and fy_id = :fyId
                   and device_id is not distinct from cast(:deviceId as uuid)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("docType", docType).addValue("fyId", fyId).addValue("deviceId", deviceId),
                (rs, n) -> new Values(rs.getString("prefix"), rs.getInt("padding"), rs.getLong("next_value"),
                        rs.getBoolean("is_active"))).stream().findFirst();
    }

    private boolean exists(String sql, UUID tenantId, UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject(sql,
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), Boolean.class));
    }

    private static MapSqlParameterSource values(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("prefix", v.prefix())
                .addValue("padding", v.padding()).addValue("nextValue", v.nextValue())
                .addValue("active", v.active()).addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }
}
