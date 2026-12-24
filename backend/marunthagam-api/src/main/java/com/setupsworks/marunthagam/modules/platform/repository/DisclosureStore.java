package com.setupsworks.marunthagam.modules.platform.repository;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Plain JDBC on {@code disclosure_credit} (V202612222600). Anyone may read the published rows (RLS); staff read and
 * write all of them.
 */
@Repository
public class DisclosureStore {

    @io.swagger.v3.oas.annotations.media.Schema(name = "DisclosureCredit")
    public record Credit(UUID id, String reporterName, String reporterLink, String title, String severity,
            LocalDate reportedOn, LocalDate fixedOn, boolean published, long version) {
    }

    private static final String COLUMNS = "id, reporter_name, reporter_link, title, severity, reported_on, fixed_on, published, version";

    private final NamedParameterJdbcTemplate jdbc;

    DisclosureStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Credit row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Date fixed = rs.getDate("fixed_on");
        return new Credit(rs.getObject("id", UUID.class), rs.getString("reporter_name"), rs.getString("reporter_link"),
                rs.getString("title"), rs.getString("severity"), rs.getDate("reported_on").toLocalDate(),
                fixed == null ? null : fixed.toLocalDate(), rs.getBoolean("published"), rs.getLong("version"));
    }

    /** What the public page shows: published only, newest fix first. */
    public List<Credit> published() {
        return jdbc.query("select " + COLUMNS + " from disclosure_credit where published order by fixed_on desc, reporter_name",
                DisclosureStore::row);
    }

    public List<Credit> all(int limit) {
        return jdbc.query("select " + COLUMNS + " from disclosure_credit order by published, reported_on desc, reporter_name limit :n",
                new MapSqlParameterSource("n", limit), DisclosureStore::row);
    }

    public Optional<Credit> credit(UUID id) {
        return jdbc.query("select " + COLUMNS + " from disclosure_credit where id = :id", new MapSqlParameterSource("id", id),
                DisclosureStore::row).stream().findFirst();
    }

    public void insert(UUID id, String name, String link, String title, String severity, LocalDate reportedOn,
            LocalDate fixedOn, boolean published, UUID by, Instant now) {
        jdbc.update("""
                insert into disclosure_credit (id, reporter_name, reporter_link, title, severity, reported_on, fixed_on,
                    published, created_at, created_by, updated_at, updated_by)
                values (:id, :n, :l, :t, :s, :ro, :fo, :p, :now, :by, :now, :by)""",
                params(id, name, link, title, severity, reportedOn, fixedOn, published).addValue("now", java.sql.Timestamp.from(now))
                        .addValue("by", by));
    }

    public boolean update(UUID id, long version, String name, String link, String title, String severity,
            LocalDate reportedOn, LocalDate fixedOn, boolean published, UUID by, Instant now) {
        return jdbc.update("""
                update disclosure_credit set reporter_name = :n, reporter_link = :l, title = :t, severity = :s,
                    reported_on = :ro, fixed_on = :fo, published = :p, updated_at = :now, updated_by = :by,
                    version = version + 1
                where id = :id and version = :v""",
                params(id, name, link, title, severity, reportedOn, fixedOn, published).addValue("v", version)
                        .addValue("now", java.sql.Timestamp.from(now)).addValue("by", by)) == 1;
    }

    private static MapSqlParameterSource params(UUID id, String name, String link, String title, String severity,
            LocalDate reportedOn, LocalDate fixedOn, boolean published) {
        return new MapSqlParameterSource("id", id).addValue("n", name).addValue("l", link).addValue("t", title)
                .addValue("s", severity).addValue("ro", Date.valueOf(reportedOn))
                .addValue("fo", fixedOn == null ? null : Date.valueOf(fixedOn)).addValue("p", published);
    }
}
