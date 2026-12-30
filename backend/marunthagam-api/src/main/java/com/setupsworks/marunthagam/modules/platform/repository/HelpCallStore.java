package com.setupsworks.marunthagam.modules.platform.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Set-up call requests as staff see them: only through the {@code platform_help_call*} functions, never the tenant's table. */
@Repository
public class HelpCallStore {

    public record Row(UUID id, UUID tenantId, String business, String code, String status, LocalDate preferredDate, String window,
            String phone, String language, String note, Instant requestedAt, UUID helperId, String helperName, Instant scheduledAt,
            Instant closedAt, String outcome, long version) {
    }

    private static final String OPEN = " where (status = 'DONE') = :done";

    private final NamedParameterJdbcTemplate jdbc;

    HelpCallStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(boolean done) {
        Long n = jdbc.queryForObject("select count(*) from platform_help_calls()" + OPEN, new MapSqlParameterSource("done", done), Long.class);
        return n == null ? 0 : n;
    }

    /** Open: the next call first, by its time or else the day asked for. Finished: the latest first. */
    public List<Row> page(boolean done, int page, int size) {
        String order = done ? "closed_at desc" : "coalesce(scheduled_at, preferred_date::timestamptz), requested_at";
        return jdbc.query("select * from platform_help_calls()" + OPEN + " order by " + order + ", id limit :size offset :offset",
                new MapSqlParameterSource("done", done).addValue("size", size).addValue("offset", (long) page * size), HelpCallStore::row);
    }

    public Optional<Row> find(UUID id) {
        return jdbc.query("select * from platform_help_calls() where id = :id", new MapSqlParameterSource("id", id), HelpCallStore::row)
                .stream().findFirst();
    }

    public boolean schedule(UUID id, long version, UUID helperId, Instant at) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select platform_help_call_schedule(:id, :version, :helper, :at)",
                new MapSqlParameterSource("id", id).addValue("version", version).addValue("helper", helperId).addValue("at", Timestamp.from(at)),
                Boolean.class));
    }

    public boolean close(UUID id, long version, UUID staffId, String outcome) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select platform_help_call_close(:id, :version, :staff, :outcome)",
                new MapSqlParameterSource("id", id).addValue("version", version).addValue("staff", staffId).addValue("outcome", outcome),
                Boolean.class));
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class), rs.getString("business"), rs.getString("code"),
                rs.getString("status"), rs.getObject("preferred_date", LocalDate.class), rs.getString("time_window"), rs.getString("phone"),
                rs.getString("language"), rs.getString("note"), instant(rs, "requested_at"), rs.getObject("helper_id", UUID.class),
                rs.getString("helper_name"), instant(rs, "scheduled_at"), instant(rs, "closed_at"), rs.getString("outcome"), rs.getLong("version"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
