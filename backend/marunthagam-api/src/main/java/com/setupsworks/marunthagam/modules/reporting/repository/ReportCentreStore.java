package com.setupsworks.marunthagam.modules.reporting.repository;

import java.sql.Date;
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

/** The report catalogue (platform data) and one person's favourites, recent reports and saved filters: plain JDBC under the caller's RLS tenant. */
@Repository
public class ReportCentreStore {

    public record ReportType(String code, String group, String label, String description, String route,
            String permission, boolean dateRange, boolean search) {
    }

    public record Recent(String code, Instant openedAt) {
    }

    public record SavedFilter(UUID id, String reportCode, String name, LocalDate from, LocalDate to, String search,
            long version) {
    }

    private static final RowMapper<ReportType> TYPE = (rs, n) -> new ReportType(rs.getString("code"),
            rs.getString("group_label"), rs.getString("label"), rs.getString("description"), rs.getString("route"),
            rs.getString("permission_code"), rs.getBoolean("supports_date_range"), rs.getBoolean("supports_search"));

    private static final RowMapper<SavedFilter> FILTER = (rs, n) -> new SavedFilter(rs.getObject("id", UUID.class),
            rs.getString("report_code"), rs.getString("name"), local(rs.getDate("date_from")),
            local(rs.getDate("date_to")), rs.getString("search"), rs.getLong("version"));

    private static final String FILTER_SQL = "select id, report_code, name, date_from, date_to, search, version "
            + "from report_saved_filter where tenant_id = :t and user_id = :u ";

    private final NamedParameterJdbcTemplate jdbc;

    ReportCentreStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static LocalDate local(Date d) {
        return d == null ? null : d.toLocalDate();
    }

    private static MapSqlParameterSource who(UUID tenantId, UUID userId) {
        return new MapSqlParameterSource("t", tenantId).addValue("u", userId);
    }

    public List<ReportType> types() {
        return jdbc.query("select code, group_label, label, description, route, permission_code, "
                + "supports_date_range, supports_search from report_type order by sort_order", TYPE);
    }

    public List<String> favourites(UUID tenantId, UUID userId) {
        return jdbc.queryForList("select report_code from report_favourite where tenant_id = :t and user_id = :u "
                + "order by created_at, id", who(tenantId, userId), String.class);
    }

    /** Adding twice is fine: the unique key keeps one row. */
    public void addFavourite(UUID tenantId, UUID userId, String code, Instant now) {
        jdbc.update("""
                insert into report_favourite (id, tenant_id, user_id, report_code, created_at, created_by,
                    updated_at, updated_by, version)
                values (:id, :t, :u, :c, :now, :u, :now, :u, 0)
                on conflict (tenant_id, user_id, report_code) do nothing""",
                who(tenantId, userId).addValue("id", Uuids.v7()).addValue("c", code).addValue("now", Timestamp.from(now)));
    }

    public void removeFavourite(UUID tenantId, UUID userId, String code) {
        jdbc.update("delete from report_favourite where tenant_id = :t and user_id = :u and report_code = :c",
                who(tenantId, userId).addValue("c", code));
    }

    public List<Recent> recent(UUID tenantId, UUID userId) {
        return jdbc.query("select report_code, last_opened_at from report_recent where tenant_id = :t and user_id = :u "
                + "order by last_opened_at desc", who(tenantId, userId),
                (rs, n) -> new Recent(rs.getString("report_code"), rs.getTimestamp("last_opened_at").toInstant()));
    }

    /** Notes that the report was opened now, then keeps only the {@code keep} most recent for the person. */
    public void touchRecent(UUID tenantId, UUID userId, String code, Instant now, int keep) {
        jdbc.update("""
                insert into report_recent (tenant_id, user_id, report_code, last_opened_at) values (:t, :u, :c, :now)
                on conflict (tenant_id, user_id, report_code) do update set last_opened_at = excluded.last_opened_at""",
                who(tenantId, userId).addValue("c", code).addValue("now", Timestamp.from(now)));
        jdbc.update("""
                delete from report_recent where tenant_id = :t and user_id = :u and report_code in (
                    select report_code from report_recent where tenant_id = :t and user_id = :u
                    order by last_opened_at desc offset :keep)""", who(tenantId, userId).addValue("keep", keep));
    }

    public List<SavedFilter> filters(UUID tenantId, UUID userId) {
        return jdbc.query(FILTER_SQL + "order by created_at desc, id", who(tenantId, userId), FILTER);
    }

    public Optional<SavedFilter> filter(UUID tenantId, UUID userId, UUID id) {
        return jdbc.query(FILTER_SQL + "and id = :id", who(tenantId, userId).addValue("id", id), FILTER).stream()
                .findFirst();
    }

    public int countFilters(UUID tenantId, UUID userId, String code) {
        Integer n = jdbc.queryForObject("select count(*) from report_saved_filter where tenant_id = :t and user_id = :u "
                + "and report_code = :c", who(tenantId, userId).addValue("c", code), Integer.class);
        return n == null ? 0 : n;
    }

    public boolean nameTaken(UUID tenantId, UUID userId, String code, String name) {
        Integer n = jdbc.queryForObject("select count(*) from report_saved_filter where tenant_id = :t and user_id = :u "
                + "and report_code = :c and lower(name) = lower(:name)",
                who(tenantId, userId).addValue("c", code).addValue("name", name), Integer.class);
        return n != null && n > 0;
    }

    public UUID insertFilter(UUID tenantId, UUID userId, String code, String name, LocalDate from, LocalDate to,
            String search, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into report_saved_filter (id, tenant_id, user_id, report_code, name, date_from, date_to, search,
                    created_at, created_by, updated_at, updated_by, version)
                values (:id, :t, :u, :c, :name, :from, :to, :search, :now, :u, :now, :u, 0)""",
                who(tenantId, userId).addValue("id", id).addValue("c", code).addValue("name", name)
                        .addValue("from", from == null ? null : Date.valueOf(from))
                        .addValue("to", to == null ? null : Date.valueOf(to)).addValue("search", search)
                        .addValue("now", Timestamp.from(now)));
        return id;
    }

    public boolean deleteFilter(UUID tenantId, UUID userId, UUID id) {
        return jdbc.update("delete from report_saved_filter where tenant_id = :t and user_id = :u and id = :id",
                who(tenantId, userId).addValue("id", id)) == 1;
    }
}
